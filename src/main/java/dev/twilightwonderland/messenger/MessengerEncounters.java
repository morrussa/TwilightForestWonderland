package dev.twilightwonderland.messenger;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.config.WonderlandConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class MessengerEncounters {
    private static final String DELIVERED = "rabbitLetterDelivered";
    private static final String NEXT = "rabbitNextAttempt";
    private static final String LEGACY_LATCH = "rabbitParasiteLatchAt";
    private static final Map<UUID, RabbitMessenger> ACTIVE = new HashMap<>();

    public static boolean delivered(ServerPlayer player) {
        return player.getPersistentData().getCompound(TwilightWonderland.MOD_ID).getBoolean(DELIVERED)
                || CompanionVessel.record(player).whiteRabbitSlain();
    }

    /** Only migrate unfinished kill payouts. Old saves with an established companion keep her. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        if (!data.contains(LEGACY_LATCH)) return;
        data.remove(LEGACY_LATCH);
        data.putBoolean(DELIVERED, true);
        CompanionVessel.onMessengerSlain(player);
    }

    /** Every terminal route uses the same server-side claim, including two hits in one tick. */
    public static boolean claimDelivery(ServerPlayer player) {
        CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        if (data.getBoolean(DELIVERED) || CompanionVessel.record(player).whiteRabbitSlain()) return false;
        data.putBoolean(DELIVERED, true);
        data.remove(NEXT);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
        return true;
    }

    private static void schedule(ServerPlayer player, long tick) {
        CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        data.putLong(NEXT, tick);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player instanceof net.minecraftforge.common.util.FakePlayer
                || player.tickCount % 20 != 0
                || !player.isAlive() || player.isSpectator() || player.isCreative() || player.isSleeping()) return;
        if (!WonderlandConfig.RABBIT_MESSENGER_ENABLED.get()
                || !MessengerResources.packaged()
                || !player.level().dimension().equals(WonderlandLevels.KEY)
                || delivered(player) || CompanionVessel.record(player).whiteRabbitSlain()
                || ACTIVE.containsKey(player.getUUID())) return;
        long now = player.serverLevel().getGameTime();
        CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        if (!data.contains(NEXT)) {
            schedule(player, now + 100);
            return;
        }
        if (now < data.getLong(NEXT) || ACTIVE.size() >= 16) return;
        if (player.getLastHurtByMob() != null && player.tickCount - player.getLastHurtByMobTimestamp() < 100) return;
        RabbitMessenger rabbit = spawn(player, false);
        schedule(player, now + (rabbit == null ? 100 : WonderlandConfig.RABBIT_MESSENGER_RETRY.get()));
    }

    @Nullable
    public static RabbitMessenger spawn(ServerPlayer player, boolean resetDelivery) {
        if (ACTIVE.containsKey(player.getUUID()) || !player.isAlive() || player.isSpectator()
                || !player.level().dimension().equals(WonderlandLevels.KEY)
                || CompanionVessel.record(player).whiteRabbitSlain()
                || !resetDelivery && delivered(player)) return null;
        Optional<Vec3> place = findSpawn(player);
        if (place.isEmpty()) return null;
        RabbitMessenger rabbit = MessengerEntities.RABBIT.get().create(player.serverLevel());
        if (rabbit == null) return null;
        Vec3 at = place.get();
        rabbit.moveTo(at.x, at.y, at.z, player.getYRot() + 180, 0);
        rabbit.bind(player);
        if (!player.serverLevel().addFreshEntity(rabbit)) return null;
        if (resetDelivery) {
            CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
            data.remove(DELIVERED);
            player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
        }
        ACTIVE.put(player.getUUID(), rabbit);
        schedule(player, player.serverLevel().getGameTime() + WonderlandConfig.RABBIT_MESSENGER_RETRY.get());
        return rabbit;
    }

    /** At most 24 x 9 candidates, every 5 seconds after a failed attempt. Never loads terrain. */
    public static Optional<Vec3> findSpawn(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 forward = Vec3.directionFromRotation(0, player.getYRot());
        for (int attempt = 0; attempt < 24; attempt++) {
            double angle = (attempt / 2 + 1) * .22 * (attempt % 2 == 0 ? 1 : -1);
            Vec3 direction = forward.yRot((float) angle);
            BlockPos column = BlockPos.containing(player.position().add(direction.scale(5 + attempt % 4)));
            if (!loadedBetween(level, player.blockPosition(), column)) continue;
            for (int dy = 4; dy >= -4; dy--) {
                BlockPos feet = column.offset(0, dy, 0);
                if (!level.getWorldBorder().isWithinBounds(feet) || feet.getY() <= level.getMinBuildHeight()
                        || feet.getY() + 2 >= level.getMaxBuildHeight()) continue;
                if (!level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), net.minecraft.core.Direction.UP)
                        || !level.getFluidState(feet).isEmpty() || !level.getFluidState(feet.above()).isEmpty()) continue;
                Vec3 at = Vec3.atBottomCenterOf(feet);
                AABB space = new AABB(at.x - .3, at.y, at.z - .3, at.x + .3, at.y + 1.9, at.z + .3);
                if (!level.noCollision(space)) continue;
                var hit = level.clip(new net.minecraft.world.level.ClipContext(player.getEyePosition(), at.add(0, .5, 0),
                        net.minecraft.world.level.ClipContext.Block.COLLIDER,
                        net.minecraft.world.level.ClipContext.Fluid.NONE, player));
                if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) return Optional.of(at);
            }
        }
        return Optional.empty();
    }

    private static boolean loadedBetween(ServerLevel level, BlockPos from, BlockPos to) {
        for (int x = Math.min(from.getX(), to.getX()) >> 4; x <= Math.max(from.getX(), to.getX()) >> 4; x++)
            for (int z = Math.min(from.getZ(), to.getZ()) >> 4; z <= Math.max(from.getZ(), to.getZ()) >> 4; z++)
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
        return true;
    }

    @SubscribeEvent public static void left(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof RabbitMessenger rabbit)
            rabbit.recipientId().ifPresent(id -> ACTIVE.remove(id, rabbit));
    }

    private static void removeFor(ServerPlayer player) {
        RabbitMessenger rabbit = ACTIVE.remove(player.getUUID());
        if (rabbit != null) rabbit.discard();
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) removeFor(player);
    }

    @SubscribeEvent public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            removeFor(player);
            if (event.getTo().equals(WonderlandLevels.KEY) && !delivered(player))
                schedule(player, player.serverLevel().getGameTime() + 100);
        }
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { ACTIVE.clear(); }
    private MessengerEncounters() {}
}
