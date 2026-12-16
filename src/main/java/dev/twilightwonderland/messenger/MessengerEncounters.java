package dev.twilightwonderland.messenger;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.TwilightWonderland;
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
    private static final String PARASITE_LATCH_AT = "rabbitParasiteLatchAt";
    private static final long PARASITE_DELAY_TICKS = 180L; // 9 seconds after slaying the beast messenger
    private static final Map<UUID, RabbitMessenger> ACTIVE = new HashMap<>();

    public static boolean delivered(ServerPlayer player) {
        return player.getPersistentData().getCompound(TwilightWonderland.MOD_ID).getBoolean(DELIVERED);
    }

    /**
     * Schedules the 00:00 Watch to quietly weld itself onto the chest of a player who slew the
     * killer-rabbit messenger instead of speaking with her — turning their "victory" into dread.
     */
    public static void scheduleParasiticLatch(ServerPlayer player) {
        if (player == null || player.isCreative() || player.isSpectator()) return;
        if (dev.twilightwonderland.companion.SevenCursesWatch.isEquipped(player)) return;
        CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        data.putLong(PARASITE_LATCH_AT, player.serverLevel().getGameTime() + PARASITE_DELAY_TICKS);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
    }

    private static void tickParasiticLatch(ServerPlayer player) {
        CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        if (!data.contains(PARASITE_LATCH_AT)) return;
        long triggerAt = data.getLong(PARASITE_LATCH_AT);
        if (player.serverLevel().getGameTime() < triggerAt) return;

        data.remove(PARASITE_LATCH_AT);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, data);

        if (dev.twilightwonderland.companion.SevenCursesWatch.isEquipped(player)) return;
        net.minecraft.world.item.ItemStack charm = new net.minecraft.world.item.ItemStack(
                dev.twilightwonderland.item.WonderlandItems.RABBIT_CHARM.get());
        boolean bound = dev.twilightwonderland.companion.SevenCursesWatch.tryForceEquip(player, charm);
        if (!bound && !player.getInventory().add(charm)) {
            player.drop(charm, false);
        }
        int curSen = dev.twilightwonderland.sen.PlayerSen.get(player);
        dev.twilightwonderland.sen.PlayerSen.set(player, Math.max(0, curSen - 18));

        if (dev.twilightwonderland.sound.WonderlandSounds.FLESH_TUG.isPresent()) {
            player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.FLESH_TUG.get(),
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.72F, 0.90F);
        }
        if (dev.twilightwonderland.sound.WonderlandSounds.CHEST_CLOCK_PULSE.isPresent()) {
            player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.CHEST_CLOCK_PULSE.get(),
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.85F, 0.92F);
        }
        if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()) {
            player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.get(),
                    net.minecraft.sounds.SoundSource.NEUTRAL, 0.56F, 0.96F);
        }
        dev.twilightwonderland.companion.CompanionNetwork.sendRabbitNarration(player,
                dev.twilightwonderland.companion.CompanionNetwork.DialogueSpeaker.WHITE_RABBIT,
                net.minecraft.network.chat.Component
                        .translatable("dialogue.twilight_wonderland.rabbit.parasite_latch")
                        .withStyle(net.minecraft.ChatFormatting.DARK_RED, net.minecraft.ChatFormatting.ITALIC),
                dev.twilightwonderland.companion.CompanionDialogue.Mood.UNCANNY);
    }

    /** Every terminal route uses the same server-side claim, including two hits in one tick. */
    public static boolean claimDelivery(ServerPlayer player) {
        CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        if (data.getBoolean(DELIVERED)) return false;
        data.putBoolean(DELIVERED, true);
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
        if (player.level().dimension().equals(WonderlandLevels.KEY)) {
            tickParasiticLatch(player);
        }
        if (!WonderlandConfig.RABBIT_MESSENGER_ENABLED.get()
                || !MessengerResources.packaged()
                || !player.level().dimension().equals(WonderlandLevels.KEY)
                || delivered(player) || ACTIVE.containsKey(player.getUUID())) return;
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
