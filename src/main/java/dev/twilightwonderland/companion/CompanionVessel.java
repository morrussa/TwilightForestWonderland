package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.hallucination.HallucinationSystem;
import dev.twilightwonderland.isolation.ForkLevel;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.messenger.MessengerResources;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Server-authoritative Soul-Vessel manager for the Zero-Hour / Future Rabbit watch & companion,
 * including the non-dismissible two-tier mental pollution state and temporary chemical sedation.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class CompanionVessel {
    public static final String VESSEL_TAG = "companionVessel";
    public static final String CHARM_MIRROR_TAG = "CompanionMirror";
    public static final int SEDATION_DURATION_TICKS = 36000; // 30 minutes (default syringe)
    public static final int TABLET_SEDATION_DURATION_TICKS = 12000; // 10 minutes (default tablets)
    private static final int POLLUTION_LINE_COUNT = 6;

    private static final SoundEvent[] PHANTOM_SOUNDS = {
            SoundEvents.WOODEN_DOOR_OPEN,
            SoundEvents.AMETHYST_BLOCK_CHIME,
            SoundEvents.AMBIENT_CAVE.get(),
            SoundEvents.ENDERMAN_STARE,
            SoundEvents.GRAVEL_STEP,
            SoundEvents.WARDEN_HEARTBEAT
    };

    private static final Map<UUID, WonderlandCompanion> ACTIVE = new HashMap<>();
    private static final Map<UUID, CompanionRecord> CACHE = new HashMap<>();

    public enum SedationResult {
        SHORTENED_AND_SEDATED,
        SEDATED_ONLY,
        CALM_USE
    }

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
        syncAllCharms(player, rec);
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

    public static boolean toggleWithCharm(ServerPlayer player, @Nullable ItemStack charm, @Nullable Vec3 preferredPos) {
        if (active(player) != null) {
            boolean ok = recall(player, false);
            if (charm != null) syncCharmStack(charm, record(player));
            return ok;
        }
        boolean ok = manifest(player, preferredPos) != null;
        if (charm != null) syncCharmStack(charm, record(player));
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

        SevenCursesWatch.refreshProgressMask(player);
        CompanionRecord rec = record(player);
        if (rec.rewinding() && !player.getAbilities().instabuild) {
            int totalSec = Math.max(1, (rec.rewindTicks() + 19) / 20);
            String clock = "%02d:%02d".formatted(totalSec / 60, totalSec % 60);
            player.displayClientMessage(Component.translatable(
                    "message.twilight_wonderland.companion_rewinding", clock)
                    .withStyle(ChatFormatting.DARK_RED), true);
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

    /**
     * Shatters the watch straight into the "Future Rabbit" mental pollution state (triggered either
     * by the manifested companion taking fatal damage or by Stage VI Revive Armor saving the owner).
     */
    public static void shatterWatchIntoFuture(ServerPlayer owner, boolean fromReviveArmor) {
        WonderlandCompanion existing = active(owner);
        if (existing != null) {
            existing.smoke(28);
            ACTIVE.remove(owner.getUUID(), existing);
            existing.discard();
        }
        CompanionRecord rec = record(owner);
        SevenCursesWatch.restoreFromOneHpMode(owner, rec, !fromReviveArmor);
        int baseCooldown = WonderlandConfig.COMPANION_REWIND_COOLDOWN.get();
        rec.triggerRewind(baseCooldown);
        saveRecord(owner);

        owner.playNotifySound(SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 0.45F, 0.65F);
        owner.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 0.55F);
        int mins = Math.max(1, (baseCooldown + 1199) / 1200);
        String msgKey = fromReviveArmor
                ? "message.twilight_wonderland.watch_revive_shattered"
                : "message.twilight_wonderland.companion_rewound";
        owner.sendSystemMessage(Component.translatable(msgKey, mins)
                .withStyle(ChatFormatting.DARK_RED));
    }

    public static void rewindFromLethalDamage(WonderlandCompanion companion) {
        ServerPlayer owner = companion.resolveOwner();
        companion.smoke(28);
        companion.ownerId().ifPresent(id -> ACTIVE.remove(id, companion));
        companion.discard();
        if (owner != null) {
            shatterWatchIntoFuture(owner, false);
        }
    }

    /**
     * Applies temporary syringe suppression. Never permanently disables future pollution.
     */
    public static SedationResult applySedativeSuppression(ServerPlayer player) {
        return applySedativeSuppression(player, true);
    }

    public static SedationResult applySedativeSuppression(ServerPlayer player, boolean injection) {
        CompanionRecord rec = record(player);
        int duration = injection
                ? WonderlandConfig.SEDATIVE_SYRINGE_DURATION_TICKS.get()
                : WonderlandConfig.SEDATIVE_TABLETS_DURATION_TICKS.get();
        boolean hasHallucinations = SevenCursesWatch.isEquipped(player) && rec.reversedCount() > 0;
        boolean activeIncident = rec.rewinding() || hasHallucinations;
        boolean shortened = rec.applySedation(duration, injection);
        saveRecord(player);
        HallucinationSystem.sync(player, true);
        if (!activeIncident) {
            return SedationResult.CALM_USE;
        }
        return shortened ? SedationResult.SHORTENED_AND_SEDATED : SedationResult.SEDATED_ONLY;
    }

    public static boolean syncCharmStack(ItemStack stack, CompanionRecord rec) {
        if (stack.isEmpty() || !stack.is(WonderlandItems.RABBIT_CHARM.get())) return false;
        CompoundTag mirror = stack.getOrCreateTagElement(CHARM_MIRROR_TAG);
        boolean changed = !rec.taskId().toString().equals(mirror.getString("Task"))
                || Math.abs(mirror.getFloat("Health") - rec.health()) > 0.01F
                || mirror.getInt("UsedSlots") != rec.occupiedSlots()
                || mirror.getInt("RewindTicks") != rec.rewindTicks()
                || mirror.getInt("SedationTicks") != rec.sedationTicks()
                || mirror.getBoolean("Manifested") != rec.manifested()
                || mirror.getInt("ProgMask") != rec.progressMask()
                || mirror.getInt("Bond") != rec.bond()
                || mirror.getInt("ArchiveMask") != rec.archiveMask();
        if (!changed) return false;
        mirror.putString("Task", rec.taskId().toString());
        mirror.putFloat("Health", rec.health());
        mirror.putInt("UsedSlots", rec.occupiedSlots());
        mirror.putInt("RewindTicks", rec.rewindTicks());
        mirror.putInt("SedationTicks", rec.sedationTicks());
        mirror.putBoolean("Manifested", rec.manifested());
        mirror.putInt("ProgMask", rec.progressMask());
        mirror.putInt("Bond", rec.bond());
        mirror.putInt("ArchiveMask", rec.archiveMask());
        return true;
    }

    private static void syncAllCharms(ServerPlayer player, CompanionRecord rec) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack item = player.getInventory().getItem(i);
            if (item.is(WonderlandItems.RABBIT_CHARM.get())) {
                syncCharmStack(item, rec);
            }
        }
        CuriosApi.getCuriosInventory(player).ifPresent(inv ->
                inv.getStacksHandler(SevenCursesWatch.SLOT_CHARM).ifPresent(handler -> {
                    IDynamicStackHandler stacks = handler.getStacks();
                    for (int i = 0; i < stacks.getSlots(); i++) {
                        ItemStack equipped = stacks.getStackInSlot(i);
                        if (equipped.is(WonderlandItems.RABBIT_CHARM.get())) {
                            ItemStack copy = equipped.copy();
                            if (syncCharmStack(copy, rec)) {
                                stacks.setStackInSlot(i, copy);
                            }
                        }
                    }
                }));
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

    /** Applies one eldritch "Future Leak" pulse during meltdown. */
    public static boolean tryApplyFutureLeakPulse(ServerPlayer player) {
        CompanionRecord rec = record(player);
        if (!rec.rewinding() || !WonderlandConfig.FUTURE_LEAK_ENABLED.get()) {
            return false;
        }
        if (player.isCreative() || player.isSpectator() || !player.isAlive()) return false;

        boolean sedated = rec.sedated();
        int nextSen = PlayerSen.get(player) - 3;
        PlayerSen.set(player, nextSen);
        player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, sedated ? 35 : 55, 0, true, false, true));
        player.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, sedated ? 0.35F : 0.55F, 0.72F);

        boolean deepPollution = !sedated && PlayerSen.get(player) <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
        if (deepPollution) {
            if (player.getRandom().nextBoolean()) {
                player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 55, 0, true, false, true));
            } else {
                player.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 55, 0, true, false, true));
            }
            if (player.level() instanceof ServerLevel server) {
                server.sendParticles(player, ParticleTypes.REVERSE_PORTAL, false,
                        player.getX(), player.getY() + 1.0, player.getZ(),
                        10, 0.45, 0.55, 0.45, 0.04);
                server.sendParticles(player, ParticleTypes.ASH, false,
                        player.getX(), player.getY() + 1.1, player.getZ(),
                        8, 0.5, 0.5, 0.5, 0.02);
            }
        }

        if (player.getRandom().nextFloat() < (deepPollution ? 0.65F : 0.45F)) {
            int idx = player.getRandom().nextInt(POLLUTION_LINE_COUNT);
            player.displayClientMessage(Component.translatable("dialogue.twilight_wonderland.future_pollution." + idx)
                    .withStyle(ChatFormatting.DARK_RED), true);
        } else {
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.future_leak_pulse")
                    .withStyle(ChatFormatting.DARK_RED), true);
        }
        return true;
    }

    private static void triggerPhantomSound(ServerPlayer player) {
        if (player.isCreative() || player.isSpectator() || !player.isAlive()) return;
        SoundEvent sound = PHANTOM_SOUNDS[player.getRandom().nextInt(PHANTOM_SOUNDS.length)];
        float pitch = 0.65F + player.getRandom().nextFloat() * 0.45F;
        player.playNotifySound(sound, SoundSource.AMBIENT, 0.38F, pitch);
    }

    @SubscribeEvent
    public static void playerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player instanceof FakePlayer) {
            return;
        }
        CompanionRecord rec = record(player);
        rec.tickAuxiliary();

        if (rec.rewinding()) {
            boolean cleanBeforeFinish = rec.rewindSurvivedClean();
            if (rec.tickRewind()) {
                int newTier = cleanBeforeFinish ? rec.addBond(8) : -1;
                saveRecord(player);
                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.75F, 1.45F);
                player.sendSystemMessage(Component.translatable("message.twilight_wonderland.companion_rewind_ready")
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
                if (cleanBeforeFinish) {
                    CompanionSync.sendRabbitLine(player, Component.translatable(
                            "dialogue.twilight_wonderland.companion.survived_future")
                            .withStyle(ChatFormatting.WHITE));
                }
                if (newTier > 0) {
                    CompanionSync.announceCalibrationRankUp(player, null, newTier);
                }
            } else if (player.tickCount % 20 == 0) {
                syncAllCharms(player, rec);
                if (SevenCursesWatch.isEquipped(player) && WonderlandConfig.FUTURE_LEAK_ENABLED.get()) {
                    int pulseInterval = rec.sedated() ? 480 : 240;
                    if (player.tickCount % pulseInterval == 0) {
                        tryApplyFutureLeakPulse(player);
                    }
                    if (!rec.sedated()
                            && PlayerSen.get(player) <= WonderlandConfig.LOW_SEN_THRESHOLD.get()
                            && player.tickCount % 420 == 120) {
                        triggerPhantomSound(player);
                    }
                }
            }
        }
        if (player.tickCount % 20 != 0) return;

        WonderlandCompanion companion = active(player);
        if (companion != null && companion.level() != player.serverLevel()) {
            handleLevelMismatch(player, rec, companion);
        } else if (companion == null && rec.manifested() && !rec.rewinding() && player.isAlive() && !player.isSpectator()) {
            findSafeSpotNear(player).ifPresent(spot -> spawnAt(player, rec, spot));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerDied(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
            CompanionRecord rec = record(player);
            if (rec.rewinding()) {
                rec.markRewindDeath();
                saveRecord(player);
            }
        }
    }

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
