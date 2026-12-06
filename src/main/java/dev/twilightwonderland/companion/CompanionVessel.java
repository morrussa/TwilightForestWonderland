package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.isolation.ForkLevel;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.messenger.MessengerResources;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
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

/**
 * Server-authoritative Soul-Vessel manager inspired by TouhouLittleMaid's SmartSlab.
 * Guarantees single active instance per player, zero-loss cross-dimension / ForkLevel routing,
 * and automatic Zero-Hour Rewind instead of permanent NPC death.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class CompanionVessel {
    public static final String VESSEL_TAG = "companionVessel";
    public static final String CHARM_MIRROR_TAG = "CompanionMirror";

    private static final Map<UUID, WonderlandCompanion> ACTIVE = new HashMap<>();
    private static final Map<UUID, CompanionRecord> CACHE = new HashMap<>();

    public static CompanionRecord record(ServerPlayer player) {
        return CACHE.computeIfAbsent(player.getUUID(), id -> {
            CompoundTag root = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
            CompanionRecord loaded = CompanionRecord.load(root.getCompound(VESSEL_TAG));
            loaded.satchel().addListener(container -> saveRecord(player));
            return loaded;
        });
    }

    public static SimpleContainer satchel(ServerPlayer player) {
        return record(player).satchel();
    }

    public static void saveRecord(ServerPlayer player) {
        CompanionRecord rec = CACHE.get(player.getUUID());
        if (rec == null) return;
        WonderlandCompanion active = ACTIVE.get(player.getUUID());
        if (active != null && active.isAlive()) {
            rec.setHealth(active.getHealth());
            rec.setTaskId(active.currentTask().id());
        }
        CompoundTag root = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        root.put(VESSEL_TAG, rec.save());
        player.getPersistentData().put(TwilightWonderland.MOD_ID, root);
        syncHeldCharms(player, rec);
    }

    @Nullable
    public static WonderlandCompanion active(ServerPlayer player) {
        WonderlandCompanion current = ACTIVE.get(player.getUUID());
        if (current != null && (!current.isAlive() || current.isRemoved())) {
            ACTIVE.remove(player.getUUID(), current);
            return null;
        }
        return current;
    }

    public static boolean toggleWithCharm(ServerPlayer player, ItemStack charm, @Nullable Vec3 preferredPos) {
        if (active(player) != null) {
            boolean ok = recall(player, false);
            syncCharmStack(charm, record(player));
            return ok;
        }
        boolean ok = manifest(player, preferredPos) != null;
        syncCharmStack(charm, record(player));
        return ok;
    }

    @Nullable
    public static WonderlandCompanion manifest(ServerPlayer player, @Nullable Vec3 preferredPos) {
        if (!MessengerResources.packaged()) {
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.rabbit_assets_pending"), true);
            return null;
        }
        WonderlandCompanion existing = active(player);
        if (existing != null) return existing;
        if (!player.isAlive() || player.isSpectator()) return null;

        CompanionRecord rec = record(player);
        if (rec.rewinding() && !player.getAbilities().instabuild) {
            int secs = Math.max(1, (rec.rewindTicks() + 19) / 20);
            player.displayClientMessage(Component.translatable(
                    "message.twilight_wonderland.companion_rewinding", secs)
                    .withStyle(ChatFormatting.GRAY), true);
            return null;
        }
        if (rec.rewinding()) rec.clearRewind();

        Optional<Vec3> spot = preferredPos != null
                ? validateSpot(player.serverLevel(), preferredPos).or(() -> findSafeSpotNear(player))
                : findSafeSpotNear(player);
        if (spot.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.companion_no_space")
                    .withStyle(ChatFormatting.GRAY), true);
            return null;
        }

        WonderlandCompanion companion = spawnAt(player, rec, spot.get());
        if (companion == null) return null;
        rec.setManifested(true);
        saveRecord(player);
        companion.smoke(16);
        companion.gestureTalk(35);
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.65F, 1.25F);
        player.displayClientMessage(Component.translatable(
                "message.twilight_wonderland.companion_manifested",
                Component.translatable(companion.currentTask().translationKey()))
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        return companion;
    }

    @Nullable
    private static WonderlandCompanion spawnAt(ServerPlayer player, CompanionRecord rec, Vec3 at) {
        WonderlandCompanion companion = CompanionEntities.ALICE_COMPANION.get().create(player.serverLevel());
        if (companion == null) return null;
        companion.moveTo(at.x, at.y, at.z, player.getYRot() + 180.0F, 0.0F);
        companion.bind(player, rec);
        if (!player.serverLevel().addFreshEntity(companion)) return null;
        ACTIVE.put(player.getUUID(), companion);
        return companion;
    }

    public static boolean recall(ServerPlayer player, boolean silent) {
        WonderlandCompanion companion = active(player);
        CompanionRecord rec = record(player);
        rec.setManifested(false);
        if (companion == null) {
            saveRecord(player);
            return false;
        }
        rec.setHealth(companion.getHealth());
        rec.setTaskId(companion.currentTask().id());
        ACTIVE.remove(player.getUUID(), companion);
        if (!silent) {
            companion.smoke(18);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.6F, 0.9F);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.companion_recalled")
                    .withStyle(ChatFormatting.GRAY), true);
        }
        companion.discard();
        saveRecord(player);
        return true;
    }

    public static CompanionTask cycleTask(ServerPlayer player, @Nullable ItemStack charm) {
        CompanionRecord rec = record(player);
        CompanionTask next = CompanionTasks.next(rec.taskId());
        return setTask(player, next, charm);
    }

    public static CompanionTask setTask(ServerPlayer player, CompanionTask task, @Nullable ItemStack charm) {
        CompanionRecord rec = record(player);
        rec.setTaskId(task.id());
        WonderlandCompanion companion = active(player);
        if (companion != null) {
            companion.applyTask(task, player);
            companion.gestureTalk(35);
        }
        saveRecord(player);
        if (charm != null) syncCharmStack(charm, rec);
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.55F, 1.35F);
        player.displayClientMessage(Component.translatable(
                "message.twilight_wonderland.companion_task_changed",
                Component.translatable(task.translationKey())).withStyle(ChatFormatting.LIGHT_PURPLE), true);
        return task;
    }

    public static void rewindFromLethalDamage(WonderlandCompanion companion) {
        ServerPlayer owner = companion.resolveOwner();
        companion.smoke(24);
        companion.ownerId().ifPresent(id -> ACTIVE.remove(id, companion));
        if (owner != null) {
            CompanionRecord rec = record(owner);
            int cooldown = WonderlandConfig.COMPANION_REWIND_COOLDOWN.get();
            rec.triggerRewind(cooldown);
            saveRecord(owner);
            owner.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.NEUTRAL, 0.7F, 0.75F);
            owner.sendSystemMessage(Component.translatable(
                    "message.twilight_wonderland.companion_rewound", Math.max(1, cooldown / 20))
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        companion.discard();
    }

    public static void syncCharmStack(ItemStack stack, CompanionRecord rec) {
        if (stack.isEmpty() || !stack.is(WonderlandItems.RABBIT_CHARM.get())) return;
        CompoundTag mirror = stack.getOrCreateTagElement(CHARM_MIRROR_TAG);
        mirror.putString("Task", rec.taskId().toString());
        mirror.putFloat("Health", rec.health());
        mirror.putInt("UsedSlots", rec.occupiedSlots());
        mirror.putInt("RewindTicks", rec.rewindTicks());
        mirror.putBoolean("Manifested", rec.manifested());
    }

    private static void syncHeldCharms(ServerPlayer player, CompanionRecord rec) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack item = player.getInventory().getItem(i);
            if (item.is(WonderlandItems.RABBIT_CHARM.get())) {
                syncCharmStack(item, rec);
            }
        }
    }

    public static Optional<Vec3> validateSpot(ServerLevel level, Vec3 pos) {
        BlockPos feet = BlockPos.containing(pos);
        if (!level.hasChunk(feet.getX() >> 4, feet.getZ() >> 4)) return Optional.empty();
        if (!level.getWorldBorder().isWithinBounds(feet)
                || feet.getY() <= level.getMinBuildHeight()
                || feet.getY() + 2 >= level.getMaxBuildHeight()) {
            return Optional.empty();
        }
        if (!level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                || !level.getFluidState(feet).isEmpty()
                || !level.getFluidState(feet.above()).isEmpty()) {
            return Optional.empty();
        }
        Vec3 centered = new Vec3(pos.x, feet.getY(), pos.z);
        AABB box = new AABB(centered.x - 0.3, centered.y, centered.z - 0.3,
                centered.x + 0.3, centered.y + 1.82, centered.z + 0.3);
        return level.noCollision(box) ? Optional.of(centered) : Optional.empty();
    }

    /** Bounded safe-ground search near the owner; never forces chunk loading. */
    public static Optional<Vec3> findSafeSpotNear(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 forward = Vec3.directionFromRotation(0.0F, player.getYRot());
        for (int i = 0; i < 16; i++) {
            double angle = (i == 0) ? 0.0 : ((i + 1) / 2) * 0.45 * (i % 2 == 0 ? 1 : -1);
            double dist = 1.6 + (i % 3) * 0.75;
            Vec3 horizontal = player.position().add(forward.yRot((float) angle).scale(dist));
            BlockPos col = BlockPos.containing(horizontal);
            if (!level.hasChunk(col.getX() >> 4, col.getZ() >> 4)) continue;
            for (int dy = 2; dy >= -3; dy--) {
                BlockPos feet = col.offset(0, dy, 0);
                Optional<Vec3> candidate = validateSpot(level, Vec3.atBottomCenterOf(feet));
                if (candidate.isPresent()) return candidate;
            }
        }
        return validateSpot(level, Vec3.atBottomCenterOf(player.blockPosition()));
    }

    @SubscribeEvent
    public static void playerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player instanceof FakePlayer) {
            return;
        }
        CompanionRecord rec = record(player);
        if (rec.tickRewind()) {
            saveRecord(player);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.65F, 1.45F);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.companion_rewind_ready")
                    .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        }
        if (player.tickCount % 20 != 0) return;

        WonderlandCompanion companion = active(player);
        if (companion != null && companion.level() != player.serverLevel()) {
            handleLevelMismatch(player, rec, companion);
        } else if (companion == null && rec.manifested() && !rec.rewinding() && player.isAlive() && !player.isSpectator()) {
            // Re-manifest cleanly after login, respawn, or temporary tight-corridor transfer
            findSafeSpotNear(player).ifPresent(spot -> spawnAt(player, rec, spot));
        }
    }

    /** Called by PlayerTickEvent AND directly testable on ServerPlayer fixtures (including ForkLevel switches). */
    public static void syncLevelTransition(ServerPlayer player) {
        CompanionRecord rec = record(player);
        WonderlandCompanion companion = active(player);
        if (companion != null && companion.level() != player.serverLevel()) {
            handleLevelMismatch(player, rec, companion);
        }
    }

    private static void handleLevelMismatch(ServerPlayer player, CompanionRecord rec, WonderlandCompanion oldCompanion) {
        rec.setHealth(oldCompanion.getHealth());
        rec.setTaskId(oldCompanion.currentTask().id());
        ACTIVE.remove(player.getUUID(), oldCompanion);
        boolean wasInFork = oldCompanion.level() instanceof ForkLevel;
        oldCompanion.discard();

        // If she was following, seamlessly manifest beside the owner in the new dimension / ForkLevel.
        // If she was in STAY inside a transient ForkLevel, protect her from branch retirement by folding into the charm.
        if (CompanionTasks.byId(rec.taskId()).followsOwner() && player.isAlive() && !player.isSpectator()) {
            Optional<Vec3> spot = findSafeSpotNear(player);
            if (spot.isPresent()) {
                WonderlandCompanion fresh = spawnAt(player, rec, spot.get());
                if (fresh != null) {
                    fresh.smoke(10);
                    saveRecord(player);
                    return;
                }
            }
            // Keep manifested=true so she reappears as soon as the player steps onto open ground
            saveRecord(player);
        } else if (wasInFork) {
            rec.setManifested(false);
            saveRecord(player);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.companion_fork_recalled")
                    .withStyle(ChatFormatting.GRAY), true);
        } else {
            rec.setManifested(false);
            saveRecord(player);
        }
    }

    @SubscribeEvent
    public static void entityLeft(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof WonderlandCompanion companion) {
            companion.ownerId().ifPresent(id -> ACTIVE.remove(id, companion));
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        WonderlandCompanion companion = ACTIVE.remove(player.getUUID());
        if (companion != null && companion.isAlive()) {
            CompanionRecord rec = record(player);
            rec.setHealth(companion.getHealth());
            rec.setTaskId(companion.currentTask().id());
            saveRecord(player);
            companion.discard();
        }
        CACHE.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void clonePlayer(PlayerEvent.Clone event) {
        CACHE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        ACTIVE.clear();
        CACHE.clear();
    }

    private CompanionVessel() {}
}
