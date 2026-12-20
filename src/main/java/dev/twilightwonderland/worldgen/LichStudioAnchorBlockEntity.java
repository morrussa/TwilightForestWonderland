package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.combat.lich.LichEntities;
import dev.twilightwonderland.combat.lich.WonderlandLich;
import dev.twilightwonderland.config.WonderlandConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import twilightforest.init.TFBlocks;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Orchestrates the Lich Tower top-floor Painter studio:
 * <ol>
 *   <li>Stages {@link WonderlandLich} in {@code DORMANT_PAINTER} as soon as a player enters the top court.</li>
 *   <li>Extinguishes and re-ignites all court candles &amp; chandeliers during the blackout beat.</li>
 *   <li>Knocks over the studio stool, topples the easel, and removes the leaning greatsword on transformation.</li>
 *   <li>Rights the easel to {@link LichStudioEaselBlock.Stage#REVEALED} once the Lich dies and dissolves.</li>
 * </ol>
 */
public final class LichStudioAnchorBlockEntity extends BlockEntity {
    public enum Stage {
        WAITING,
        PAINTER_ACTIVE,
        COMBAT_ACTIVE,
        CONQUERED
    }

    private static final double COURT_WAKE_RADIUS = 17.0D;
    private static final int PROP_SCAN_RADIUS = 15;
    private static final int LIGHT_SCAN_H_RADIUS = 16;
    private static final int LIGHT_SCAN_DOWN = 2;
    private static final int LIGHT_SCAN_UP = 18;

    private Stage stage = Stage.WAITING;
    @Nullable
    private UUID lichUuid;
    @Nullable
    private BlockPos easelPos;
    @Nullable
    private BlockPos stoolPos;
    @Nullable
    private BlockPos swordPos;
    private final List<BlockPos> extinguishedLights = new ArrayList<>();
    private int scanCooldown;

    public LichStudioAnchorBlockEntity(BlockPos pos, BlockState state) {
        super(LichTowerBlocks.LICH_STUDIO_ANCHOR_BE.get(), pos, state);
    }

    public Stage stage() {
        return stage;
    }

    @Nullable
    public BlockPos easelPos() {
        return easelPos;
    }

    @Nullable
    public BlockPos swordPos() {
        return swordPos;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, LichStudioAnchorBlockEntity be) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        if (be.isRemoved() || be.stage == Stage.CONQUERED) {
            return;
        }
        if (be.scanCooldown > 0) {
            be.scanCooldown--;
            return;
        }
        be.scanCooldown = 10;

        if (server.getDifficulty() == Difficulty.PEACEFUL) {
            return;
        }

        if (be.stage == Stage.WAITING) {
            boolean reworked = WonderlandConfig.wonderlandLichEnabled();
            if (!be.hasPlayerOnCourt(server, !reworked)) return;
            if (reworked) {
                be.spawnDormantPainter(server);
            } else if (WonderlandLevels.isWonderland(server)) {
                // New courts no longer contain a tier-3 seal. Preserve its vanilla fallback.
                server.setBlockAndUpdate(pos, TFBlocks.LICH_BOSS_SPAWNER.get().defaultBlockState());
            }
            return;
        }

        // getEntity only searches visible sections. The persisted UUID is a reservation
        // until that exact boss confirms destruction or the painting confirms conquest.
        if (be.lichUuid != null) {
            Entity existing = server.getEntity(be.lichUuid);
            if (existing instanceof WonderlandLich lich) {
                if (lich.isDeadOrDying()) {
                    return;
                }
                if (!lich.twilightWonderland$combat().isStudioIntro() && be.stage == Stage.PAINTER_ACTIVE) {
                    be.stage = Stage.COMBAT_ACTIVE;
                    be.setChanged();
                }
                return;
            }
            Boolean conquered = LichStudioOutcomes.get(server).take(be.lichUuid);
            if (conquered != null) {
                be.finishEncounter(server, conquered);
            } else if (be.easelPos != null && server.hasChunkAt(be.easelPos)) {
                BlockState es = server.getBlockState(be.easelPos);
                if (es.getBlock() instanceof LichStudioEaselBlock
                        && es.getValue(LichStudioEaselBlock.STAGE) == LichStudioEaselBlock.Stage.REVEALED) {
                    be.stage = Stage.CONQUERED;
                    be.lichUuid = null;
                    be.setChanged();
                    return;
                }
            }
        }
    }

    public boolean owns(WonderlandLich lich) {
        return lich.level() == level && lich.getUUID().equals(lichUuid);
    }

    public static void finishEncounter(ServerLevel server, BlockPos pos, WonderlandLich lich, boolean conquered) {
        if (!server.hasChunkAt(pos)) {
            LichStudioOutcomes.get(server).record(lich.getUUID(), conquered);
        } else if (server.getBlockEntity(pos) instanceof LichStudioAnchorBlockEntity studio && studio.owns(lich)) {
            studio.finishEncounter(server, conquered);
        }
    }

    private void finishEncounter(ServerLevel server, boolean conquered) {
        if (!extinguishedLights.isEmpty()) reigniteCourtLights(server);
        if (conquered) {
            revealStudioPainting(server);
            return;
        }
        lichUuid = null;
        stage = Stage.WAITING;
        setChanged();
    }

    private boolean hasPlayerOnCourt(ServerLevel server, boolean requireProgress) {
        AABB box = new AABB(worldPosition).inflate(COURT_WAKE_RADIUS, 8.0, COURT_WAKE_RADIUS);
        for (Player p : server.getEntitiesOfClass(Player.class, box)) {
            if (p.isSpectator() || !p.isAlive()) {
                continue;
            }
            if (p.getY() >= worldPosition.getY() - 2.5D && p.getY() <= worldPosition.getY() + 14.0D
                    && (!requireProgress || LichSealBlock.hasTowerProgress(server, p))) {
                return true;
            }
        }
        return false;
    }

    /** Discovers studio props around this anchor regardless of Jigsaw rotation. */
    public void discoverProps(ServerLevel server) {
        easelPos = null;
        stoolPos = null;
        swordPos = null;
        for (BlockPos p : BlockPos.betweenClosed(
                worldPosition.offset(-PROP_SCAN_RADIUS, -1, -PROP_SCAN_RADIUS),
                worldPosition.offset(PROP_SCAN_RADIUS, 3, PROP_SCAN_RADIUS))) {
            if (!server.hasChunkAt(p)) continue;
            BlockState s = server.getBlockState(p);
            if (s.getBlock() instanceof LichStudioEaselBlock && easelPos == null) {
                easelPos = p.immutable();
            } else if (s.getBlock() instanceof LichStudioStoolBlock && stoolPos == null) {
                stoolPos = p.immutable();
            } else if (s.getBlock() instanceof LichStudioSwordBlock && swordPos == null) {
                swordPos = p.immutable();
            }
        }
        setChanged();
    }

    /** Spawns (or re-stages) the dormant Painter sitting on his stool facing the easel. */
    @Nullable
    public WonderlandLich spawnDormantPainter(ServerLevel server) {
        if (isRemoved() || level != server || stage == Stage.CONQUERED) return null;
        if (lichUuid != null) {
            return server.getEntity(lichUuid) instanceof WonderlandLich existing ? existing : null;
        }
        discoverProps(server);
        WonderlandLich lich = LichEntities.WONDERLAND_LICH.get().create(server);
        if (lich == null) {
            return null;
        }

        // Compute seated position & yaw facing the easel (back toward the stairs!).
        double sx = stoolPos != null ? stoolPos.getX() + 0.5 : worldPosition.getX() - 1.0;
        double sy = stoolPos != null ? stoolPos.getY() : worldPosition.getY();
        double sz = stoolPos != null ? stoolPos.getZ() + 0.5 : worldPosition.getZ() + 0.5;
        float facingYaw = 90.0F; // Default facing West (-X)
        if (easelPos != null) {
            double dx = (easelPos.getX() + 0.5) - sx;
            double dz = (easelPos.getZ() + 0.5) - sz;
            if (dx * dx + dz * dz > 0.01) {
                facingYaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
            }
        }

        lich.moveTo(sx, sy, sz, facingYaw, 0.0F);
        lich.setYBodyRot(facingYaw);
        lich.setYHeadRot(facingYaw);
        lich.finalizeSpawn(server, server.getCurrentDifficultyAt(worldPosition), MobSpawnType.STRUCTURE, null, null);
        lich.setRestrictionPoint(GlobalPos.of(server.dimension(), worldPosition));
        lich.setPersistenceRequired();
        lich.twilightWonderland$enterStudioPainter(worldPosition, easelPos, swordPos, facingYaw);
        if (!server.addFreshEntity(lich) || lich.isRemoved()) return null;

        this.lichUuid = lich.getUUID();
        this.stage = Stage.PAINTER_ACTIVE;
        setChanged();
        return lich;
    }

    /** Extinguishes every candle and Lich chandelier in the court simultaneously! */
    public void extinguishCourtLights(ServerLevel server) {
        extinguishedLights.clear();
        for (BlockPos p : BlockPos.betweenClosed(
                worldPosition.offset(-LIGHT_SCAN_H_RADIUS, -LIGHT_SCAN_DOWN, -LIGHT_SCAN_H_RADIUS),
                worldPosition.offset(LIGHT_SCAN_H_RADIUS, LIGHT_SCAN_UP, LIGHT_SCAN_H_RADIUS))) {
            if (!server.hasChunkAt(p)) continue;
            BlockState s = server.getBlockState(p);
            if (s.getBlock() instanceof CandleBlock && s.hasProperty(CandleBlock.LIT) && s.getValue(CandleBlock.LIT)) {
                server.setBlock(p, s.setValue(CandleBlock.LIT, false), Block.UPDATE_ALL);
                extinguishedLights.add(p.immutable());
                server.sendParticles(ParticleTypes.SMOKE, p.getX() + 0.5, p.getY() + 0.45, p.getZ() + 0.5,
                        3, 0.1, 0.1, 0.1, 0.01);
            } else if (s.getBlock() instanceof LichChandelierBlock && s.getValue(LichChandelierBlock.LIT)) {
                server.setBlock(p, s.setValue(LichChandelierBlock.LIT, false), Block.UPDATE_ALL);
                extinguishedLights.add(p.immutable());
                server.sendParticles(ParticleTypes.SMOKE, p.getX() + 0.5, p.getY() + 0.6, p.getZ() + 0.5,
                        4, 0.25, 0.15, 0.25, 0.015);
            }
        }
        server.playSound(null, worldPosition, SoundEvents.CANDLE_EXTINGUISH, SoundSource.BLOCKS, 2.2F, 0.65F);
        server.playSound(null, worldPosition, SoundEvents.PHANTOM_FLAP, SoundSource.AMBIENT, 1.3F, 0.55F);
        setChanged();
    }

    /** Peak-darkness swap: knocks over stool, topples easel face-down, removes wall-leaning sword. */
    @Nullable
    public Vec3 flipStudioPropsToCombat(ServerLevel server) {
        if (easelPos == null || stoolPos == null) {
            discoverProps(server);
        }
        if (stoolPos != null && server.hasChunkAt(stoolPos)) {
            BlockState ss = server.getBlockState(stoolPos);
            if (ss.getBlock() instanceof LichStudioStoolBlock && !ss.getValue(LichStudioStoolBlock.KNOCKED)) {
                server.setBlock(stoolPos, ss.setValue(LichStudioStoolBlock.KNOCKED, true), Block.UPDATE_ALL);
            }
        }
        if (easelPos != null && server.hasChunkAt(easelPos)) {
            BlockState es = server.getBlockState(easelPos);
            if (es.getBlock() instanceof LichStudioEaselBlock) {
                server.setBlock(easelPos, es.setValue(LichStudioEaselBlock.STAGE, LichStudioEaselBlock.Stage.TOPPLED), Block.UPDATE_ALL);
            }
        }
        Vec3 drawPoint = null;
        if (swordPos != null && server.hasChunkAt(swordPos)) {
            BlockState ws = server.getBlockState(swordPos);
            if (ws.getBlock() instanceof LichStudioSwordBlock) {
                server.removeBlock(swordPos, false);
            }
            // Stand one block inward toward the court center from the wall-leaning sword.
            Vec3 toCenter = Vec3.atBottomCenterOf(worldPosition).subtract(Vec3.atBottomCenterOf(swordPos));
            Vec3 flat = new Vec3(toCenter.x, 0.0, toCenter.z);
            Vec3 inward = flat.lengthSqr() > 0.01 ? flat.normalize().scale(1.1) : Vec3.ZERO;
            drawPoint = Vec3.atBottomCenterOf(swordPos).add(inward);
        }
        stage = Stage.COMBAT_ACTIVE;
        setChanged();
        return drawPoint;
    }

    /** Re-ignites all candles & chandeliers extinguished during the blackout. */
    public void reigniteCourtLights(ServerLevel server) {
        if (extinguishedLights.isEmpty()) {
            // Fallback scan if loaded from an older save mid-blackout.
            for (BlockPos p : BlockPos.betweenClosed(
                    worldPosition.offset(-LIGHT_SCAN_H_RADIUS, -LIGHT_SCAN_DOWN, -LIGHT_SCAN_H_RADIUS),
                    worldPosition.offset(LIGHT_SCAN_H_RADIUS, LIGHT_SCAN_UP, LIGHT_SCAN_H_RADIUS))) {
                if (!server.hasChunkAt(p)) continue;
                BlockState s = server.getBlockState(p);
                if (s.getBlock() instanceof CandleBlock && s.hasProperty(CandleBlock.LIT) && !s.getValue(CandleBlock.LIT)) {
                    server.setBlock(p, s.setValue(CandleBlock.LIT, true), Block.UPDATE_ALL);
                } else if (s.getBlock() instanceof LichChandelierBlock && !s.getValue(LichChandelierBlock.LIT)) {
                    server.setBlock(p, s.setValue(LichChandelierBlock.LIT, true), Block.UPDATE_ALL);
                }
            }
        } else {
            for (BlockPos p : extinguishedLights) {
                if (!server.hasChunkAt(p)) continue;
                BlockState s = server.getBlockState(p);
                if (s.getBlock() instanceof CandleBlock && s.hasProperty(CandleBlock.LIT)) {
                    server.setBlock(p, s.setValue(CandleBlock.LIT, true), Block.UPDATE_ALL);
                } else if (s.getBlock() instanceof LichChandelierBlock) {
                    server.setBlock(p, s.setValue(LichChandelierBlock.LIT, true), Block.UPDATE_ALL);
                }
            }
            extinguishedLights.clear();
        }
        server.playSound(null, worldPosition, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.1F, 0.72F);
        setChanged();
    }

    /** Rights the studio easel after death so the Alice-on-Naga painting stands permanently revealed. */
    private void revealStudioPainting(ServerLevel server) {
        if (easelPos == null) {
            discoverProps(server);
        }
        if (easelPos != null && server.hasChunkAt(easelPos)) {
            // Face the revealed canvas inward toward the court center so approaching players see it immediately.
            int dx = worldPosition.getX() - easelPos.getX();
            int dz = worldPosition.getZ() - easelPos.getZ();
            Direction faceCenter = Math.abs(dx) >= Math.abs(dz)
                    ? (dx >= 0 ? Direction.EAST : Direction.WEST)
                    : (dz >= 0 ? Direction.SOUTH : Direction.NORTH);
            BlockState revealed = LichTowerBlocks.LICH_STUDIO_EASEL.get().defaultBlockState()
                    .setValue(LichStudioEaselBlock.FACING, faceCenter)
                    .setValue(LichStudioEaselBlock.STAGE, LichStudioEaselBlock.Stage.REVEALED);
            server.setBlock(easelPos, revealed, Block.UPDATE_ALL);
            server.sendParticles(ParticleTypes.END_ROD,
                    easelPos.getX() + 0.5, easelPos.getY() + 1.1, easelPos.getZ() + 0.5,
                    18, 0.35, 0.45, 0.35, 0.02);
        }
        stage = Stage.CONQUERED;
        lichUuid = null;
        setChanged();
    }

    /** Resets the studio cleanly back to the pre-combat painting scene (used by debug/test fixtures). */
    public void resetStudio(ServerLevel server) {
        if (lichUuid != null && server.getEntity(lichUuid) == null) return;
        reigniteCourtLights(server);
        discoverProps(server);
        if (easelPos != null && server.hasChunkAt(easelPos)) {
            BlockState es = server.getBlockState(easelPos);
            if (es.getBlock() instanceof LichStudioEaselBlock) {
                server.setBlock(easelPos, es.setValue(LichStudioEaselBlock.STAGE, LichStudioEaselBlock.Stage.UPRIGHT_PAINTING), Block.UPDATE_ALL);
            }
        }
        if (stoolPos != null && server.hasChunkAt(stoolPos)) {
            BlockState ss = server.getBlockState(stoolPos);
            if (ss.getBlock() instanceof LichStudioStoolBlock) {
                server.setBlock(stoolPos, ss.setValue(LichStudioStoolBlock.KNOCKED, false), Block.UPDATE_ALL);
            }
        }
        if (lichUuid != null && server.getEntity(lichUuid) instanceof WonderlandLich old) {
            old.discard();
        }
        lichUuid = null;
        stage = Stage.WAITING;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("Stage", stage.name());
        if (lichUuid != null) tag.putUUID("LichUuid", lichUuid);
        if (easelPos != null) tag.putLong("EaselPos", easelPos.asLong());
        if (stoolPos != null) tag.putLong("StoolPos", stoolPos.asLong());
        if (swordPos != null) tag.putLong("SwordPos", swordPos.asLong());
        if (!extinguishedLights.isEmpty()) {
            ListTag list = new ListTag();
            for (BlockPos p : extinguishedLights) {
                list.add(LongTag.valueOf(p.asLong()));
            }
            tag.put("ExtinguishedLights", list);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        try {
            stage = Stage.valueOf(tag.getString("Stage"));
        } catch (IllegalArgumentException e) {
            stage = Stage.WAITING;
        }
        lichUuid = tag.hasUUID("LichUuid") ? tag.getUUID("LichUuid") : null;
        if (stage == Stage.CONQUERED) lichUuid = null;
        else if (lichUuid == null) stage = Stage.WAITING;
        else if (stage == Stage.WAITING) stage = Stage.PAINTER_ACTIVE;
        easelPos = tag.contains("EaselPos") ? BlockPos.of(tag.getLong("EaselPos")) : null;
        stoolPos = tag.contains("StoolPos") ? BlockPos.of(tag.getLong("StoolPos")) : null;
        swordPos = tag.contains("SwordPos") ? BlockPos.of(tag.getLong("SwordPos")) : null;
        extinguishedLights.clear();
        if (tag.contains("ExtinguishedLights", Tag.TAG_LIST)) {
            ListTag list = tag.getList("ExtinguishedLights", Tag.TAG_LONG);
            for (int i = 0; i < list.size(); i++) {
                extinguishedLights.add(BlockPos.of(((LongTag) list.get(i)).getAsLong()));
            }
        }
    }
}
