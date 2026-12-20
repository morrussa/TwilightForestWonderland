package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.WonderlandLevels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import twilightforest.init.TFBlocks;
import twilightforest.util.LandmarkUtil;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;

/**
 * One shaft, one shared save: no player flags, item keys or global dimension cache.
 *
 * <p>Tiers 0–2 each hold {@code charges} (3 down to 0) representing the 3 puzzle nodes or
 * shield layers sustaining that Scepter Seal. Solving all 3 nodes severs the seal permanently
 * ({@code lit=true}); tier 3 (Crown) remains a soft switch that wakes the Lich at any time.
 */
public final class LichSealBlock extends Block {
    public static final IntegerProperty TIER = IntegerProperty.create("tier", 0, 3);
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    public static final IntegerProperty CHARGES = IntegerProperty.create("charges", 0, 3);
    public static final int MEMORY = 1;
    public static final int WARD = 2;
    public static final int DRAIN = 4;
    public static final int ALL = MEMORY | WARD | DRAIN;

    private static final VoxelShape SHAPE = Block.box(1.0, 0.0, 1.0, 15.0, 16.0, 15.0);

    public LichSealBlock() {
        super(Properties.of().strength(-1, 3600000).noLootTable().noOcclusion().pushReaction(PushReaction.BLOCK)
                .sound(SoundType.AMETHYST).lightLevel(state -> state.getValue(LIT) ? 14 : 9));
        registerDefaultState(stateDefinition.any()
                .setValue(TIER, 0)
                .setValue(LIT, false)
                .setValue(CHARGES, 3));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TIER, LIT, CHARGES);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    public static boolean canInteractWithTower(ServerLevel server, Player player) {
        if (hasTowerProgress(server, player)) return true;
        player.displayClientMessage(Component.translatable("message.twilight_wonderland.lich_seal.naga"), true);
        return false;
    }

    /** Passive proximity checks must not send a hint every tick. */
    public static boolean hasTowerProgress(ServerLevel server, Player player) {
        if (!LandmarkUtil.isProgressionEnforced(server) || player.isCreative()) return true;
        var tower = server.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(LichTower.KEY);
        return !(tower instanceof LichTower landmark) || landmark.doesPlayerHaveRequiredAdvancements(player);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        if (!WonderlandLevels.isWonderland(level) || player.isSpectator()) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!canInteractWithTower(server, player)) return InteractionResult.CONSUME;

        int tier = state.getValue(TIER);
        if (state.getValue(LIT)) return hint(player, "lit_" + tier);
        if (tier == 3) {
            if (level.getDifficulty() == Difficulty.PEACEFUL) return hint(player, "peaceful");
            level.setBlockAndUpdate(pos, TFBlocks.LICH_BOSS_SPAWNER.get().defaultBlockState());
            server.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 1.3, pos.getZ() + 0.5,
                    40, 0.5, 0.7, 0.5, 0.08);
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 2.0F, 1.45F);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.lich_seal.awake",
                    Integer.bitCount(severedAt(server, pos))), true);
            return InteractionResult.CONSUME;
        }

        int remaining = state.getValue(CHARGES);
        if (remaining > 0) {
            server.sendParticles(ParticleTypes.WITCH, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5,
                    12, 0.35, 0.35, 0.35, 0.04);
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.0F, 0.65F);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.lich_seal.locked_" + tier,
                    remaining), true);
            return InteractionResult.CONSUME;
        }

        severSeal(server, pos, state, player);
        return InteractionResult.CONSUME;
    }

    /** Called by Trial 1 (Memory Easels) and Trial 3 (Soul Valves) to advance their floor's seal. */
    public static boolean advanceNearbySeal(ServerLevel server, BlockPos origin, int tier, @Nullable Player actor) {
        BlockPos sealPos = findNearestSeal(server, origin, tier, 30, 7);
        if (sealPos == null) return false;
        return decrementSealCharge(server, sealPos, actor);
    }

    /** Called by Trial 2 when a puzzle or deflected LichCrownOrb strikes the Cyan Ward Seal. */
    public static boolean hitWardSealWithOrb(ServerLevel server, BlockPos sealPos, @Nullable Player actor) {
        BlockState state = server.getBlockState(sealPos);
        if (!(state.getBlock() instanceof LichSealBlock) || state.getValue(TIER) != 1 || state.getValue(LIT)) {
            return false;
        }
        server.playSound(null, sealPos, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1.5F, 1.25F);
        server.sendParticles(ParticleTypes.FLASH, sealPos.getX() + 0.5, sealPos.getY() + 1.15, sealPos.getZ() + 0.5,
                1, 0, 0, 0, 0);
        return decrementSealCharge(server, sealPos, actor);
    }

    private static boolean decrementSealCharge(ServerLevel server, BlockPos sealPos, @Nullable Player actor) {
        BlockState state = server.getBlockState(sealPos);
        if (!(state.getBlock() instanceof LichSealBlock) || state.getValue(LIT)) return false;
        int tier = state.getValue(TIER);
        int next = Math.max(0, state.getValue(CHARGES) - 1);
        if (next == 0) {
            severSeal(server, sealPos, state.setValue(CHARGES, 0), actor);
        } else {
            server.setBlockAndUpdate(sealPos, state.setValue(CHARGES, next));
            server.sendParticles(ParticleTypes.END_ROD, sealPos.getX() + 0.5, sealPos.getY() + 1.15, sealPos.getZ() + 0.5,
                    20, 0.4, 0.5, 0.4, 0.05);
            server.playSound(null, sealPos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.6F, 0.85F + (3 - next) * 0.2F);
            Component msg = Component.translatable("message.twilight_wonderland.lich_seal.progress_" + tier, 3 - next, 3);
            notifyNearby(server, sealPos, actor, msg);
        }
        return true;
    }

    private static void severSeal(ServerLevel server, BlockPos sealPos, BlockState state, @Nullable Player actor) {
        int tier = state.getValue(TIER);
        server.setBlockAndUpdate(sealPos, state.setValue(CHARGES, 0).setValue(LIT, true));
        lightConduitChain(server, sealPos, tier);
        server.sendParticles(ParticleTypes.END_ROD, sealPos.getX() + 0.5, sealPos.getY() + 1.25, sealPos.getZ() + 0.5,
                42, 0.55, 0.75, 0.55, 0.08);
        server.playSound(null, sealPos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1.4F, 1.15F);
        server.playSound(null, sealPos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 2.0F, 0.75F + tier * 0.25F);
        Component msg = Component.translatable("message.twilight_wonderland.lich_seal.lit_" + tier);
        notifyNearby(server, sealPos, actor, msg);
    }

    private static void notifyNearby(ServerLevel server, BlockPos center, @Nullable Player actor, Component msg) {
        Set<Player> notified = new HashSet<>();
        if (actor != null) {
            actor.displayClientMessage(msg, true);
            notified.add(actor);
        }
        for (Player p : server.getEntitiesOfClass(Player.class, new AABB(center).inflate(32.0))) {
            if (notified.add(p)) {
                p.displayClientMessage(msg, true);
            }
        }
    }

    @Nullable
    public static BlockPos findNearestSeal(ServerLevel server, BlockPos origin, int tier, int hRadius, int vRadius) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos scan : BlockPos.betweenClosed(
                origin.offset(-hRadius, -vRadius, -hRadius),
                origin.offset(hRadius, vRadius, hRadius))) {
            if (!server.hasChunkAt(scan)) continue;
            BlockState s = server.getBlockState(scan);
            if (s.getBlock() instanceof LichSealBlock && s.getValue(TIER) == tier) {
                double d = scan.distSqr(origin);
                if (d < bestDist) {
                    bestDist = d;
                    best = scan.immutable();
                }
            }
        }
        return best;
    }

    /** Flood-fills adjacent {@link ScepterConduitBlock} tiles of the same tier so players see power ignite. */
    public static void lightConduitChain(ServerLevel server, BlockPos origin, int tier) {
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        for (BlockPos seed : BlockPos.betweenClosed(origin.offset(-2, -2, -2), origin.offset(2, 1, 2))) {
            BlockState s = server.getBlockState(seed);
            if (s.getBlock() instanceof ScepterConduitBlock && s.getValue(ScepterConduitBlock.TIER) == tier) {
                BlockPos imm = seed.immutable();
                if (visited.add(imm)) queue.add(imm);
            }
        }
        int steps = 0;
        while (!queue.isEmpty() && steps < 256) {
            BlockPos cur = queue.poll();
            steps++;
            BlockState s = server.getBlockState(cur);
            if (s.getBlock() instanceof ScepterConduitBlock && s.getValue(ScepterConduitBlock.TIER) == tier) {
                if (!s.getValue(ScepterConduitBlock.LIT)) {
                    server.setBlockAndUpdate(cur, s.setValue(ScepterConduitBlock.LIT, true));
                    if (steps % 3 == 0) {
                        server.sendParticles(ParticleTypes.END_ROD, cur.getX() + 0.5, cur.getY() + 1.05, cur.getZ() + 0.5,
                                2, 0.1, 0.05, 0.1, 0.01);
                    }
                }
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dy == 0 && dz == 0) continue;
                            BlockPos n = cur.offset(dx, dy, dz);
                            if (!visited.contains(n) && server.hasChunkAt(n)) {
                                BlockState ns = server.getBlockState(n);
                                if (ns.getBlock() instanceof ScepterConduitBlock
                                        && ns.getValue(ScepterConduitBlock.TIER) == tier) {
                                    visited.add(n);
                                    queue.add(n);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** One column in the boss's home chunk. Templates can vary in height and order. */
    public static int severedAt(ServerLevel level, BlockPos crown) {
        int lit = 0;
        var cursor = crown.mutable();
        for (int i = 1; i <= 112 && lit != ALL; i++) {
            BlockState below = level.getBlockState(cursor.setY(crown.getY() - i));
            if (below.getBlock() instanceof LichSealBlock && below.getValue(LIT) && below.getValue(TIER) < 3) {
                lit |= 1 << below.getValue(TIER);
            }
        }
        return lit;
    }

    private static InteractionResult hint(Player player, String key) {
        player.displayClientMessage(Component.translatable("message.twilight_wonderland.lich_seal." + key), true);
        return InteractionResult.CONSUME;
    }
}
