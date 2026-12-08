package dev.twilightwonderland.portal;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.guillotine.GuillotineBlockEntity;
import dev.twilightwonderland.guillotine.GuillotineNetwork;
import dev.twilightwonderland.guillotine.GuillotineStructure;
import dev.twilightwonderland.item.AliceArmorRewards;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;
import twilightforest.world.registration.TFGenerationSettings;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Authoritative server lifecycle for the Final Castle guillotine:
 * - First interaction: triggers the 6.2s pure first-person cinematic sequence synchronized
 *   with the BlockEntity execution animation; under pure black screen transfers the player
 *   to Overworld spawn, delivers Alice's Blue-and-White Apron, and wakes them up.
 * - Subsequent interactions: returns to Overworld spawn directly with a crisp blink,
 *   without replaying the long cinematic or duplicating the apron reward.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class GuillotineReturn {
    public static final String FIRST_USE_KEY = "guillotineFirstUseDone";
    /** 6.20s (124 ticks): fires squarely inside the post-impact pure-black silence window. */
    public static final int CINEMATIC_TRANSFER_TICKS = 124;

    private static final class ActiveSequence {
        final UUID playerId;
        final WeakReference<ServerPlayer> playerRef;
        final ServerLevel level;
        final BlockPos core;
        final Vec3 anchorPos;
        int ticks;

        ActiveSequence(ServerPlayer player, ServerLevel level, BlockPos core, Vec3 anchorPos) {
            this.playerId = player.getUUID();
            this.playerRef = new WeakReference<>(player);
            this.level = level;
            this.core = core.immutable();
            this.anchorPos = anchorPos;
        }
    }

    private static final Map<UUID, ActiveSequence> ACTIVE = new HashMap<>();

    public static boolean hasCompletedFirstUse(ServerPlayer player) {
        return player.getPersistentData().getCompound(TwilightWonderland.MOD_ID).getBoolean(FIRST_USE_KEY);
    }

    public static void markFirstUseCompleted(ServerPlayer player) {
        CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        data.putBoolean(FIRST_USE_KEY, true);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
    }

    public static boolean isInSequence(Player player) {
        return ACTIVE.containsKey(player.getUUID());
    }

    public static boolean activate(ServerPlayer player, GuillotineBlockEntity frame) {
        if (isInSequence(player)) return false;
        if (!player.level().dimension().equals(TFGenerationSettings.DIMENSION_KEY)
                || frame.getLevel() != player.level() || player.isPassenger() || player.isVehicle()
                || frame.isBusy()
                || !GuillotineStructure.canUse(player.serverLevel(), frame.getBlockPos(), player)
                || !GuillotineStructure.isComplete(player.serverLevel(), frame.getBlockPos())) {
            return false;
        }
        ServerLevel destination = player.server.overworld();
        if (destination(player, destination).isEmpty()) return false;

        // Repeat visits: immediate dignified return without replaying the full movie or re-granting the apron
        if (hasCompletedFirstUse(player)) {
            if (!performOverworldTransfer(player)) return false;
            GuillotineNetwork.quickBlink(player);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.5F, 0.75F);
            return true;
        }

        // First-time visit: launch synchronized first-person cinematic + BlockEntity execution animation
        BlockPos core = frame.getBlockPos();
        Direction facing = frame.getBlockState().getValue(GuillotineStructure.FACING);
        Vec3 startEye = player.getEyePosition();
        float startYaw = player.getYRot();
        float startPitch = player.getXRot();

        // Keep server player safely grounded in front of the scaffold during the client camera spline
        Vec3 anchor = Vec3.atBottomCenterOf(core)
                .add(facing.getStepX() * 1.65, 0.0, facing.getStepZ() * 1.65);

        player.stopUsingItem();
        player.closeContainer();
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;

        frame.startExecutionAnimation();
        ACTIVE.put(player.getUUID(), new ActiveSequence(player, player.serverLevel(), core, anchor));
        GuillotineNetwork.startCinematic(player, core, facing, startEye, startYaw, startPitch);
        return true;
    }

    public static boolean performOverworldTransfer(ServerPlayer player) {
        ServerLevel destination = player.server.overworld();
        Optional<Vec3> landing = destination(player, destination);
        if (landing.isEmpty()) return false;
        Vec3 at = landing.get();
        player.stopUsingItem();
        player.closeContainer();
        player.teleportTo(destination, at.x, at.y, at.z, player.getYRot(), 0);
        if (player.serverLevel() != destination) return false;
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        player.setPortalCooldown();
        CompanionVessel.syncLevelTransition(player);
        return true;
    }

    private static void completeFirstTime(ServerPlayer player, ActiveSequence seq) {
        ACTIVE.remove(player.getUUID());
        if (!player.isAlive() || player.hasDisconnected()) {
            cancelBlockAnim(seq);
            return;
        }
        if (performOverworldTransfer(player)) {
            markFirstUseCompleted(player);
            AliceArmorRewards.grantApron(player);
            GuillotineNetwork.wakeUp(player);
        } else {
            cancelBlockAnim(seq);
            GuillotineNetwork.abort(player);
        }
    }

    private static void cancelSequence(UUID playerId, ServerPlayer player) {
        ActiveSequence removed = ACTIVE.remove(playerId);
        if (removed != null) {
            cancelBlockAnim(removed);
            if (player != null) {
                GuillotineNetwork.abort(player);
            }
        }
    }

    private static void cancelBlockAnim(ActiveSequence seq) {
        if (seq.level.hasChunkAt(seq.core)
                && seq.level.getBlockEntity(seq.core) instanceof GuillotineBlockEntity be) {
            be.cancelExecutionAnimation();
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            ACTIVE.clear();
            return;
        }
        Iterator<Map.Entry<UUID, ActiveSequence>> it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ActiveSequence> entry = it.next();
            ActiveSequence seq = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(seq.playerId);
            if (player == null) {
                ServerPlayer candidate = seq.playerRef.get();
                if (candidate != null && !candidate.hasDisconnected()) {
                    player = candidate;
                }
            }
            if (player == null || !player.isAlive() || player.serverLevel() != seq.level) {
                it.remove();
                cancelBlockAnim(seq);
                if (player != null) GuillotineNetwork.abort(player);
                continue;
            }
            seq.ticks++;
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 0;
            if (seq.ticks >= CINEMATIC_TRANSFER_TICKS) {
                // Remove via iterator first, then complete transfer cleanly
                it.remove();
                completeFirstTime(player, seq);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttack(LivingAttackEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isInSequence(player)
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHurt(LivingHurtEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isInSequence(player)
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isInSequence(player)) {
            cancelSequence(player.getUUID(), player);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isInSequence(player)) {
            cancelSequence(player.getUUID(), null);
        }
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        ACTIVE.clear();
    }

    public static Optional<Vec3> destination(ServerPlayer player, ServerLevel overworld) {
        BlockPos personal = player.getRespawnPosition();
        if (personal != null && player.getRespawnDimension().equals(Level.OVERWORLD)) {
            overworld.getChunk(personal);
            Optional<Vec3> bed = Player.findRespawnPositionAndUseSpawnBlock(overworld, personal,
                    player.getRespawnAngle(), player.isRespawnForced(), true);
            if (bed.isPresent() && safe(overworld, player, bed.get())) return bed;
        }
        return nearWorldSpawn(overworld, player, overworld.getSharedSpawnPos());
    }

    /** Bounded search; respects the actual player's scaled hitbox and does not edit the destination. */
    public static Optional<Vec3> nearWorldSpawn(ServerLevel level, Player player, BlockPos spawn) {
        Vec3 exact = Vec3.atBottomCenterOf(spawn);
        level.getChunk(spawn);
        if (safe(level, player, exact)) return Optional.of(exact);
        for (int radius = 0; radius <= 8; radius++) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) != radius) continue;
                    int columnX = spawn.getX() + x;
                    int columnZ = spawn.getZ() + z;
                    level.getChunk(columnX >> 4, columnZ >> 4);
                    int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, columnX, columnZ);
                    Vec3 pos = Vec3.atBottomCenterOf(new BlockPos(columnX, surfaceY, columnZ));
                    if (safe(level, player, pos)) return Optional.of(pos);
                }
            }
        }
        return Optional.empty();
    }

    public static boolean safe(ServerLevel level, Player player, Vec3 at) {
        AABB box = player.getBoundingBox().move(at.subtract(player.position()));
        var border = level.getWorldBorder();
        if (box.minY < level.getMinBuildHeight() || box.maxY >= level.getMaxBuildHeight()
                || box.minX < border.getMinX() || box.maxX > border.getMaxX()
                || box.minZ < border.getMinZ() || box.maxZ > border.getMaxZ()
                || !level.noCollision(player, box)
                || level.containsAnyLiquid(box)) return false;
        BlockPos floor = BlockPos.containing(at.x, at.y - .15, at.z);
        if (level.getBlockState(floor).getCollisionShape(level, floor).isEmpty()) return false;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY - .2, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            var state = level.getBlockState(pos);
            if (state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES) || state.is(Blocks.MAGMA_BLOCK)
                    || state.is(Blocks.CACTUS) || state.is(Blocks.SWEET_BERRY_BUSH)
                    || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.WITHER_ROSE)) return false;
        }
        return true;
    }

    private GuillotineReturn() {}
}
