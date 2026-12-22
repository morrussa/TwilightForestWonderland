package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.hallucination.HallucinationSystem;
import dev.twilightwonderland.isolation.ForkLevel;
import dev.twilightwonderland.item.CalibrationLockedShapedRecipe;
import dev.twilightwonderland.item.RabbitPocketWatchItem;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.messenger.MessengerResources;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.event.CurioChangeEvent;
import top.theillusivec4.curios.api.event.SlotModifiersUpdatedEvent;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.IdentityHashMap;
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

    private static final SoundEvent[] PHANTOM_SOUNDS = {
            SoundEvents.WOODEN_DOOR_OPEN,
            SoundEvents.AMETHYST_BLOCK_CHIME,
            SoundEvents.AMBIENT_CAVE.get(),
            SoundEvents.ENDERMAN_STARE,
            SoundEvents.GRAVEL_STEP,
            SoundEvents.WARDEN_HEARTBEAT
    };

    private static final Map<UUID, WonderlandCompanion> ACTIVE = new HashMap<>();
    private static final Map<ServerPlayer, CompanionRecord> CACHE = new IdentityHashMap<>();
    private static final Map<ServerPlayer, CompanionNetwork.SyncWatchStatePacket> WATCH_STATES = new IdentityHashMap<>();
    private static final Map<ServerPlayer, PendingHug> PENDING_HUGS = new IdentityHashMap<>();
    private static final Map<UUID, ResourceLocation> LAST_ACTIVE_TASK = new HashMap<>();

    private static final class PendingHug {
        final WonderlandCompanion rabbit;
        final Vec3 rabbitPos;
        final Vec3 stumblePos;
        final float targetYaw;
        int ticksRemaining;

        PendingHug(WonderlandCompanion rabbit, Vec3 stumblePos, float targetYaw, int passThroughTicks) {
            this.rabbit = rabbit;
            this.rabbitPos = rabbit.position();
            this.stumblePos = stumblePos;
            this.targetYaw = targetYaw;
            this.ticksRemaining = passThroughTicks;
        }
    }

    public enum SedationResult {
        SHORTENED_AND_SEDATED,
        SEDATED_ONLY,
        CALM_USE
    }

    public static CompanionRecord record(ServerPlayer player) {
        return CACHE.computeIfAbsent(player, owner -> {
            CompoundTag root = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
            CompanionRecord loaded = CompanionRecord.load(root.getCompound(VESSEL_TAG));
            loaded.satchel().addListener(container -> commitChanges(player));
            return loaded;
        });
    }

    public static SimpleContainer satchel(ServerPlayer player) {
        return record(player).satchel();
    }

    /** The messenger and the watch are the same rabbit, even if a borrowed charm was used first. */
    public static void onMessengerSlain(ServerPlayer player) {
        CompanionRecord rec = record(player);
        boolean wasEmbodied = rec.embodiedAsRabbit();
        SevenCursesWatch.restoreFromOneHpMode(player, rec, true);
        rec.markWhiteRabbitSlain();
        RuleFortyTwo.endContract(player);
        if (player.containerMenu instanceof CompanionMenu) player.closeContainer();
        if (wasEmbodied) {
            dev.twilightwonderland.timestop.TimeStopSystem.endForOwner(player);
            CompanionNetwork.broadcastRabbitBody(player, false);
        }
        RabbitBodyWatchBridge.refresh(player);
        // Also cancels pending hugs, detaches any live body and commits the terminal state.
        recall(player, true);
    }

    /** Commit a gameplay change, then publish its presentation. Saving a player uses writeSnapshot only. */
    public static void commitChanges(ServerPlayer player) {
        CompanionRecord rec = CACHE.get(player);
        if (rec == null) return;
        boolean unlockedNow = rec.unlockPocketWatchLanding(WonderlandConfig.COMPANION_TELEPORT_WATCH_BOND.get());
        grantMorrowKey(player, rec);
        writeSnapshot(player);
        WonderlandCompanion active = active(player);
        if (active != null) active.syncRecordFlags(rec);
        syncAllCharms(player, rec);
        publishWatchState(player, rec);
        if (unlockedNow) announceLandingUnlock(player, active);
    }

    static void publishWatchState(ServerPlayer player) {
        CompanionRecord rec = CACHE.get(player);
        if (rec != null) publishWatchState(player, rec);
    }

    private static void publishWatchState(ServerPlayer player, CompanionRecord rec) {
        if (player.connection == null || player instanceof FakePlayer) return;
        boolean equipped = SevenCursesWatch.isEquipped(player);
        WonderlandCompanion rabbit = active(player);
        var target = equipped && rec.manifested() && !rec.rewinding() && rabbit != null
                && rabbit.level() == player.serverLevel() ? rabbit.tactics().focus() : null;
        var focus = target == null ? null : new CompanionNetwork.FocusState(target.getId(), target.getUUID(), target.getDisplayName());
        var state = new CompanionNetwork.SyncWatchStatePacket(equipped,
                rec.hasUnlockedPocketWatch(WonderlandConfig.COMPANION_TELEPORT_WATCH_BOND.get()),
                rec.manifested(), rec.rewinding(), rec.embodiedAsRabbit(), rec.taskId(),
                SevenCursesWatch.isOneHpActive(player), SevenCursesWatch.basePool(player), focus);
        var previous = WATCH_STATES.put(player, state);
        if (state.equals(previous)) return;
        CompanionNetwork.syncWatchState(player, state);
        if ((previous != null && previous.canCraft()) != state.canCraft()) {
            CalibrationLockedShapedRecipe.refreshCraftingResult(player);
        }
    }

    /** Capture live companion equipment/health and persist data without publishing side effects. */
    public static void writeSnapshot(ServerPlayer player) {
        CompanionRecord rec = CACHE.get(player);
        if (rec == null) return;
        WonderlandCompanion active = ACTIVE.get(player.getUUID());
        if (active != null && active.isAlive()) {
            rec.setHealth(active.getHealth());
            rec.setTaskId(active.currentTask().id());
            active.saveEquipmentToRecord(rec);
            active.saveCuriosToRecord(rec);
        }
        CompoundTag root = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        root.put(VESSEL_TAG, rec.save());
        player.getPersistentData().put(TwilightWonderland.MOD_ID, root);
    }

    public static void forgetRecord(ServerPlayer player) {
        cancelHug(player);
        CACHE.remove(player);
        WATCH_STATES.remove(player);
        LAST_ACTIVE_TASK.remove(player.getUUID());
        CompanionDialogue.clearHistory(player.getUUID());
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
        CompanionRecord rec = record(player);
        if (rec.whiteRabbitSlain()) return null;
        if (RuleFortyTwo.signedOff(player) && !player.isCreative()) return null;
        if (!MessengerResources.packaged()) {
            return null;
        }
        WonderlandCompanion existing = active(player);
        if (existing != null) return existing;
        if (!player.isAlive() || player.isSpectator()) return null;

        SevenCursesWatch.refreshProgressMask(player);
        if (rec.embodiedAsRabbit()) {
            // Hollow brass tick + subtle atmospheric hint pointing toward No. 115 injection
            var tickSound = PocketWatchSounds.TICK.isPresent()
                    ? PocketWatchSounds.TICK.get() : SoundEvents.UI_BUTTON_CLICK.value();
            player.playNotifySound(tickSound, SoundSource.PLAYERS, 0.45F, 0.62F);
            CompanionNetwork.sendRabbitWhisper(player, CompanionNetwork.DialogueSpeaker.INNER_VOICE,
                    Component.translatable("message.twilight_wonderland.embodied_watch_empty")
                            .withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
            return null;
        }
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
        dev.twilightwonderland.lake.PastRabbitEncounters.onWhiteRabbitManifested(player);
        rec.setManifested(true);
        commitChanges(player);
        companion.smoke(16);
        companion.gestureTalk(35);
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.65F, 1.25F);
        maybeDeliverPastRabbitConfrontation(player, rec, companion);
        return companion;
    }

    private static void maybeDeliverPastRabbitConfrontation(ServerPlayer player, CompanionRecord rec, WonderlandCompanion companion) {
        if (rec.pastRabbitStrangledInVessel() && rec.pastRabbitStrangleConfrontStep() == 0) {
            rec.setPastRabbitStrangleConfrontStep(1);
            commitChanges(player);
            companion.gestureTalk(95);
            if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()) {
                player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.get(),
                        SoundSource.NEUTRAL, 0.48F, 0.94F);
            }
            CompanionSync.sendRabbitLine(player, companion,
                    Component.translatable("dialogue.twilight_wonderland.companion.past_strangle_confrontation")
                            .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
            return;
        }
        if (!rec.pastRabbitMet() || rec.pastRabbitSlain() || rec.pastRabbitConfronted()) return;
        // Wait until the player has left the deep sanctum vault and resurfaces / summons her
        boolean inVault = dev.twilightwonderland.WonderlandLevels.isWonderland(player.serverLevel())
                && dev.twilightwonderland.worldgen.SunkenSanctumStructure.findVaultAt(player.serverLevel(), player.position()).isPresent();
        if (inVault) return;
        rec.setPastRabbitConfronted(true);
        commitChanges(player);
        companion.gestureTalk(85);
        if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()) {
            player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.get(),
                    SoundSource.NEUTRAL, 0.44F, 0.94F);
        }
        CompanionSync.sendRabbitLine(player, companion,
                Component.translatable("dialogue.twilight_wonderland.companion.past_confrontation")
                        .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
    }

    @Nullable
    private static WonderlandCompanion spawnAt(ServerPlayer player, CompanionRecord rec, Vec3 at) {
        WonderlandCompanion companion = CompanionEntities.ALICE_COMPANION.get().create(player.serverLevel());
        if (companion == null) return null;
        companion.moveTo(at.x, at.y, at.z, player.getYRot() + 180.0F, 0.0F);
        companion.bind(player, rec);
        if (!player.serverLevel().addFreshEntity(companion)) return null;
        ACTIVE.put(player.getUUID(), companion);
        dev.twilightwonderland.lake.PastRabbitEncounters.onWhiteRabbitManifested(player);
        return companion;
    }

    public static boolean recall(ServerPlayer player, boolean silent) {
        cancelHug(player);
        WonderlandCompanion companion = active(player);
        CompanionRecord rec = record(player);
        rec.setManifested(false);
        if (companion == null) {
            commitChanges(player);
            return false;
        }
        rec.setHealth(companion.getHealth());
        rec.setTaskId(companion.currentTask().id());
        companion.saveEquipmentToRecord(rec);
        companion.saveCuriosToRecord(rec);
        ACTIVE.remove(player.getUUID(), companion);
        if (!silent) {
            companion.smoke(18);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.6F, 0.9F);
            if (rec.pastRabbitStrangledInVessel() && !rec.sedated() && player.getRandom().nextFloat() < 0.35F) {
                if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.isPresent()) {
                    player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.get(),
                            SoundSource.PLAYERS, 0.44F, 0.95F);
                }
                CompanionSync.sendRabbitLine(player,
                        Component.translatable("dialogue.twilight_wonderland.companion.recalled_past_strangled")
                                .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
            }
        }
        companion.discard();
        commitChanges(player);
        return true;
    }

    public static CompanionTask cycleTask(ServerPlayer player, @Nullable ItemStack charm) {
        CompanionRecord rec = record(player);
        CompanionTask next = CompanionTasks.next(rec.taskId());
        return setTask(player, next, charm);
    }

    public static CompanionTask setTask(ServerPlayer player, CompanionTask task, @Nullable ItemStack charm) {
        CompanionRecord rec = record(player);
        if (!task.seated()) {
            LAST_ACTIVE_TASK.put(player.getUUID(), task.id());
        } else if (!CompanionTasks.byId(rec.taskId()).seated()) {
            LAST_ACTIVE_TASK.put(player.getUUID(), rec.taskId());
        }
        rec.setTaskId(task.id());
        WonderlandCompanion companion = active(player);
        if (companion != null) {
            companion.applyTask(task, player);
            companion.gestureTalk(35);
        }
        commitChanges(player);
        if (charm != null) syncCharmStack(charm, rec);
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.55F, 1.35F);
        return task;
    }

    /**
     * TouhouLittleMaid-style quick Sit / Follow toggle (Shift + Right-Click or dialogue action).
     * Remembers her previous non-seated task (Follow / Guard / Guide) when standing back up.
     *
     * @return true if she is now seated, false if she stood back up.
     */
    public static boolean toggleSitFollow(ServerPlayer player, WonderlandCompanion companion, boolean emitBubble) {
        boolean willSit = !companion.seated();
        CompanionTask targetTask;
        if (willSit) {
            if (!companion.currentTask().seated()) {
                LAST_ACTIVE_TASK.put(player.getUUID(), companion.currentTask().id());
            }
            targetTask = CompanionTasks.STAY;
        } else {
            ResourceLocation resumeId = LAST_ACTIVE_TASK.getOrDefault(player.getUUID(), CompanionTasks.IDLE_ID);
            CompanionTask candidate = CompanionTasks.byId(resumeId);
            targetTask = candidate.seated() ? CompanionTasks.IDLE : candidate;
        }
        setTask(player, targetTask, null);
        companion.wakeFromDoze();
        if (emitBubble) {
            CompanionSync.sendRabbitLine(player, companion, Component.translatable(willSit
                    ? "dialogue.twilight_wonderland.companion.sit_toggle.sit"
                    : "dialogue.twilight_wonderland.companion.sit_toggle.follow")
                    .withStyle(ChatFormatting.WHITE));
        }
        return willSit;
    }

    public static void setTargetStrategy(ServerPlayer player, CompanionTargetStrategy strategy) {
        CompanionRecord rec = record(player);
        rec.setTargetStrategy(strategy);
        WonderlandCompanion companion = active(player);
        if (companion != null) {
            companion.setTargetStrategy(strategy);
            companion.gestureTalk(25);
        }
        commitChanges(player);
        player.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.5F, 1.15F);
    }

    public static void setCombatStyle(ServerPlayer player, CompanionCombatStyle style) {
        CompanionRecord rec = record(player);
        rec.setCombatStyle(style);
        WonderlandCompanion companion = active(player);
        if (companion != null) {
            companion.setCombatStyle(style);
            companion.gestureTalk(25);
        }
        commitChanges(player);
        player.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.5F, 1.25F);
    }

    public static void setPickupEnabled(ServerPlayer player, boolean enabled) {
        CompanionRecord rec = record(player);
        rec.setPickupEnabled(enabled);
        WonderlandCompanion companion = active(player);
        if (companion != null) {
            companion.setPickupEnabled(enabled);
        }
        commitChanges(player);
        player.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.45F, enabled ? 1.2F : 0.85F);
    }

    public static boolean hasUnlockedPocketWatch(ServerPlayer player) {
        return record(player).hasUnlockedPocketWatch(WonderlandConfig.COMPANION_TELEPORT_WATCH_BOND.get());
    }

    public static boolean canCraftPocketWatch(ServerPlayer player) {
        return SevenCursesWatch.isEquipped(player) || hasUnlockedPocketWatch(player);
    }

    public static boolean handleWatchCommand(ServerPlayer player, CompanionNetwork.WatchCommand command, InteractionHand hand) {
        return handleWatchCommand(player, command, hand, null);
    }

    public static boolean handleWatchCommand(ServerPlayer player, CompanionNetwork.WatchCommand command, InteractionHand hand,
                                             @Nullable UUID preview) {
        if (!player.isAlive() || player.isSpectator()
                || !player.getItemInHand(hand).is(WonderlandItems.RABBIT_POCKET_WATCH.get())
                || !SevenCursesWatch.isEquipped(player)) return false;

        return switch (command) {
            case TOGGLE_MANIFEST -> {
                boolean wasManifested = record(player).manifested();
                if (wasManifested || active(player) != null) {
                    // Recall can clear intent even if there is no live entity to remove.
                    yield recall(player, false) || wasManifested;
                }
                yield manifest(player, null) != null;
            }
            case FOLLOW -> {
                setTask(player, CompanionTasks.IDLE, null);
                yield true;
            }
            case GUARD -> {
                setTask(player, CompanionTasks.GUARD, null);
                yield true;
            }
            case GUIDE -> {
                setTask(player, CompanionTasks.GUIDE, null);
                yield true;
            }
            case STAY -> {
                setTask(player, CompanionTasks.STAY, null);
                yield true;
            }
            case FOCUS, CLEAR_FOCUS, REGROUP -> CompanionOrders.issue(player, command, preview);
            case TIME_STOP -> handleTimeStopWatchCommand(player);
        };
    }

    private static boolean handleTimeStopWatchCommand(ServerPlayer player) {
        if (!record(player).embodiedAsRabbit()) return false;
        return dev.twilightwonderland.timestop.TimeStopSystem.toggle(player);
    }

    public static boolean isEmbodiedAsRabbit(ServerPlayer player) {
        return record(player).embodiedAsRabbit();
    }

    /**
     * Initiates the White Rabbit Hug (or Lv.3 High-Calibration Kiss) -> Stumble-Pass-Through ->
     * Rabbit Body embodiment sequence.
     */
    public static boolean startHugEmbrace(ServerPlayer player, @Nullable WonderlandCompanion companion) {
        if (player == null || !player.isAlive() || player.isSpectator()) return false;
        if (!SevenCursesWatch.isEquipped(player) && !player.getAbilities().instabuild) return false;
        CompanionRecord rec = record(player);
        if (!rec.manifested() || PENDING_HUGS.containsKey(player)) return false;
        WonderlandCompanion target = active(player);
        if (target == null || (companion != null && companion != target) || !target.belongsTo(player)
                || target.level() != player.serverLevel() || target.distanceToSqr(player) > 36.0) {
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.companion_order.absent")
                    .withStyle(ChatFormatting.GRAY), true);
            return false;
        }

        boolean kiss = rec.covenantLevel() >= 3;
        int passTicks = kiss ? 51 : 35;
        int durationTicks = kiss ? 101 : 85;
        target.startHugSequence(player, kiss, durationTicks);

        Vec3 rabbitPos = target.position();
        Vec3 dir = rabbitPos.subtract(player.position());
        Vec3 horiz = new Vec3(dir.x, 0.0, dir.z);
        float yaw = horiz.lengthSqr() > 1e-4
                ? (float) (Math.atan2(horiz.z, horiz.x) * (180.0 / Math.PI)) - 90.0F
                : player.getYRot();
        Vec3 stepThrough = horiz.lengthSqr() > 1e-4
                ? rabbitPos.add(horiz.normalize().scale(0.42))
                : rabbitPos;
        Vec3 safeDest = validateSpot(player.serverLevel(), stepThrough).orElse(rabbitPos);

        PENDING_HUGS.put(player, new PendingHug(target, safeDest, yaw, passTicks));

        if (player.level() instanceof ServerLevel server) {
            if (kiss) {
                // Black Souls-esque contrast: genuine warm crimson hearts rising alongside eldritch spores & ash
                server.sendParticles(ParticleTypes.HEART,
                        target.getX(), target.getY() + 1.48, target.getZ(),
                        3, 0.26, 0.18, 0.26, 0.012);
                server.sendParticles(ParticleTypes.CRIMSON_SPORE,
                        target.getX(), target.getY() + 1.38, target.getZ(),
                        12, 0.28, 0.30, 0.28, 0.015);
                server.sendParticles(ParticleTypes.REVERSE_PORTAL,
                        target.getX(), target.getY() + 1.25, target.getZ(),
                        8, 0.25, 0.32, 0.25, 0.02);
            }
            server.sendParticles(ParticleTypes.ASH,
                    target.getX(), target.getY() + 1.05, target.getZ(),
                    14, 0.34, 0.48, 0.34, 0.012);
        }
        CompanionNetwork.sendStartHugCinematic(player, rabbitPos, kiss, durationTicks);
        return true;
    }

    private static void cancelHug(ServerPlayer player) {
        PendingHug hug = PENDING_HUGS.remove(player);
        if (hug == null) return;
        if (!hug.rabbit.isRemoved()) hug.rabbit.cancelHugSequence();
        CompanionNetwork.cancelHugCinematic(player);
    }

    private static void tickHug(ServerPlayer player, CompanionRecord rec, PendingHug hug) {
        WonderlandCompanion companion = hug.rabbit;
        if (!player.isAlive() || player.isSpectator() || !rec.manifested()
                || active(player) != companion || companion.level() != player.serverLevel()
                || !companion.belongsTo(player) || companion.distanceToSqr(player) > 36.0
                || (!player.getAbilities().instabuild && !SevenCursesWatch.isEquipped(player))) {
            cancelHug(player);
            return;
        }
        if (--hug.ticksRemaining > 0) return;
        // The watch can move the rabbit and blocks can change during the approach.
        var level = player.serverLevel();
        var landing = player.getBoundingBox().move(hug.stumblePos.subtract(player.position()));
        if (companion.distanceToSqr(hug.rabbitPos) > 4.0
                || !level.hasChunkAt(BlockPos.containing(hug.stumblePos))
                || !level.getWorldBorder().isWithinBounds(landing)
                || level.getBlockCollisions(player, landing).iterator().hasNext()) {
            cancelHug(player);
            return;
        }
        PENDING_HUGS.remove(player);
        enterRabbitBody(player, rec, companion);

        // Place player smoothly where the White Rabbit stood as they stumble through her silhouette
        player.teleportTo(player.serverLevel(), hug.stumblePos.x, hug.stumblePos.y, hug.stumblePos.z,
                hug.targetYaw, 14.0F);
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;

        if (player.level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    hug.rabbitPos.x, hug.rabbitPos.y + 0.95, hug.rabbitPos.z,
                    26, 0.32, 0.52, 0.32, 0.04);
            server.sendParticles(ParticleTypes.SQUID_INK,
                    hug.rabbitPos.x, hug.rabbitPos.y + 0.85, hug.rabbitPos.z,
                    8, 0.24, 0.35, 0.24, 0.015);
            server.sendParticles(ParticleTypes.ASH,
                    hug.stumblePos.x, hug.stumblePos.y + 1.0, hug.stumblePos.z,
                    14, 0.35, 0.45, 0.35, 0.015);
        }
    }

    /** Direct admin/script toggle into or out of the White Rabbit's body. */
    public static void setRabbitBodyDirectly(ServerPlayer player, boolean embodied) {
        CompanionRecord rec = record(player);
        if (rec.whiteRabbitSlain()) return;
        cancelHug(player);
        if (embodied) {
            if (!rec.rewinding()) enterRabbitBody(player, rec, active(player));
        } else {
            revertFromRabbitBody(player, false);
        }
    }

    private static void enterRabbitBody(ServerPlayer player, CompanionRecord rec, @Nullable WonderlandCompanion rabbit) {
        if (rabbit != null) {
            rec.setHealth(rabbit.getHealth());
            rec.setTaskId(rabbit.currentTask().id());
            rabbit.saveEquipmentToRecord(rec);
            rabbit.saveCuriosToRecord(rec);
            ACTIVE.remove(player.getUUID(), rabbit);
            rabbit.discard();
        }
        rec.setEmbodiedAsRabbit(true);
        RabbitBodyWatchBridge.refresh(player);
        commitChanges(player);
        CompanionNetwork.broadcastRabbitBody(player, true);
    }

    /** Reverts the player back to their original body (triggered by injecting the Sedative Syringe). */
    public static boolean revertFromRabbitBody(ServerPlayer player, boolean fromSyringe) {
        CompanionRecord rec = record(player);
        if (!rec.embodiedAsRabbit()) return false;
        cancelHug(player);
        dev.twilightwonderland.timestop.TimeStopSystem.endForOwner(player);
        rec.setEmbodiedAsRabbit(false);
        RabbitBodyWatchBridge.refresh(player);
        commitChanges(player);
        CompanionNetwork.broadcastRabbitBody(player, false);

        if (player.level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.ASH,
                    player.getX(), player.getY() + 1.0, player.getZ(),
                    16, 0.35, 0.55, 0.35, 0.02);
            server.sendParticles(ParticleTypes.POOF,
                    player.getX(), player.getY() + 0.9, player.getZ(),
                    10, 0.28, 0.42, 0.28, 0.015);
        }
        if (fromSyringe) {
            player.playNotifySound(SoundEvents.PLAYER_BREATH, SoundSource.PLAYERS, 0.55F, 0.84F);
        }
        return true;
    }

    static void onContractEquipmentChanged(ServerPlayer player) {
        if (player instanceof FakePlayer) return;
        CompanionRecord rec = record(player);
        grantCommandWatch(player, rec);
        commitChanges(player);
    }

    /** The same one-time gift covers a new binding and players who bound before the wheel existed. */
    private static void grantCommandWatch(ServerPlayer player, CompanionRecord rec) {
        if (!player.isAlive() || player.isSpectator() || !SevenCursesWatch.isEquipped(player)
                || !rec.claimCommandWatchGrant()) return;
        Item item = WonderlandItems.RABBIT_POCKET_WATCH.get();
        if (player.getInventory().hasAnyMatching(stack -> stack.is(item))) return;

        ItemStack watch = new ItemStack(item);
        if (!player.getInventory().add(watch)) {
            ItemEntity drop = player.drop(watch, false);
            if (drop != null) {
                drop.setTarget(player.getUUID());
                drop.setNoPickUpDelay();
            }
        }
    }

    private static void grantMorrowKey(ServerPlayer player, CompanionRecord rec) {
        if (rec.morrowKeyGranted() || rec.bond() < CompanionRecord.CALIBRATION_LV2
                || !player.isAlive() || player.isSpectator() || player instanceof FakePlayer
                || player.connection == null || !SevenCursesWatch.isEquipped(player)) return;
        Item item = WonderlandItems.MORROW_KEY.get();
        // A full bag defers the gift. Never leave the only copy floating above the void.
        if (!player.getInventory().hasAnyMatching(stack -> stack.is(item))
                && (player.getInventory().getFreeSlot() < 0 || !player.getInventory().add(new ItemStack(item)))) return;
        if (!rec.claimMorrowKeyGrant()) return;
        player.sendSystemMessage(Component.translatable("message.twilight_wonderland.morrow_key.received")
                .withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    private static void announceLandingUnlock(ServerPlayer player, @Nullable WonderlandCompanion companion) {
        if (companion != null) {
            companion.gestureTalk(70);
        }
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.85F, 1.35F);
        // Unlock chatter belongs to no one: only a non-blocking bubble when she is already beside him.
        CompanionSync.sendRabbitBubble(player, companion, Component.translatable(
                        "dialogue.twilight_wonderland.companion.pocket_watch_gift")
                .withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    /**
     * Active Pocket Watch drag-teleport: teleports (or manifests) the White Rabbit to the chosen spot
     * and anchors her tactically there for 20 seconds (or permanently in Stay mode).
     */
    public static boolean teleportWithWatch(ServerPlayer player, Vec3 requestedTarget) {
        if (!player.isAlive() || player.isSpectator() || !isFinitePosition(requestedTarget)) return false;
        CompanionRecord rec = record(player);
        if (rec.whiteRabbitSlain()) return false;
        Item watch = WonderlandItems.RABBIT_POCKET_WATCH.get();
        if ((!player.getMainHandItem().is(watch) && !player.getOffhandItem().is(watch))
                || player.getCooldowns().isOnCooldown(watch)) return false;
        if (!hasUnlockedPocketWatch(player)) {
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.pocket_watch_locked",
                    WonderlandConfig.COMPANION_TELEPORT_WATCH_BOND.get()).withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        if (rec.rewinding() && !player.getAbilities().instabuild) {
            int totalSec = Math.max(1, (rec.rewindTicks() + 19) / 20);
            String clock = "%02d:%02d".formatted(totalSec / 60, totalSec % 60);
            player.displayClientMessage(Component.translatable(
                    "message.twilight_wonderland.companion_rewinding", clock)
                    .withStyle(ChatFormatting.DARK_RED), true);
            return false;
        }
        if (!SevenCursesWatch.isEquipped(player) && active(player) == null && !player.getAbilities().instabuild) {
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.pocket_watch_no_bond")
                    .withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        if (player.getEyePosition().distanceToSqr(requestedTarget) > RabbitPocketWatchItem.MAX_RANGE * RabbitPocketWatchItem.MAX_RANGE) {
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.pocket_watch_too_far")
                    .withStyle(ChatFormatting.GRAY), true);
            return false;
        }

        Optional<Vec3> safeSpot = validateSpot(player.serverLevel(), requestedTarget);
        if (safeSpot.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.companion_no_space")
                    .withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        Vec3 dest = safeSpot.get();
        WonderlandCompanion companion = active(player);
        if (companion == null) {
            companion = manifest(player, dest);
            if (companion == null) return false;
        } else {
            if (companion.level() != player.serverLevel()) {
                handleLevelMismatch(player, rec, companion);
                companion = active(player);
                if (companion == null) companion = manifest(player, dest);
                if (companion == null) return false;
            }
            if (companion.level() instanceof ServerLevel server) {
                server.sendParticles(ParticleTypes.REVERSE_PORTAL,
                        companion.getX(), companion.getY() + 0.9, companion.getZ(),
                        16, 0.3, 0.45, 0.3, 0.04);
            }
        }

        companion.tactics().clearOrders(companion, player);
        publishWatchState(player, rec);
        companion.stopCombat();
        companion.moveTo(dest.x, dest.y, dest.z, player.getYRot() + 180.0F, 0.0F);
        companion.setDeltaMovement(Vec3.ZERO);
        if (!companion.seated()) {
            companion.setTacticalAnchor(dest, 400);
        }
        companion.gestureTalk(25);
        ServerLevel server = player.serverLevel();
        server.sendParticles(ParticleTypes.END_ROD, dest.x, dest.y + 0.8, dest.z, 18, 0.35, 0.5, 0.35, 0.04);
        server.sendParticles(ParticleTypes.REVERSE_PORTAL, dest.x, dest.y + 0.6, dest.z, 14, 0.35, 0.4, 0.35, 0.05);
        server.playSound(null, BlockPos.containing(dest), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.85F, 1.4F);
        player.playNotifySound(SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.45F, 1.45F);
        player.getCooldowns().addCooldown(watch, RabbitPocketWatchItem.COOLDOWN_TICKS);
        return true;
    }

    public static Optional<Vec3> findSafeSpotNearTarget(Level level, Vec3 target) {
        Optional<Vec3> exact = validateSpot(level, target);
        if (exact.isPresent()) return exact;
        BlockPos base = BlockPos.containing(target);
        for (int dy : new int[]{-1, 1, -2, 2, -3, -4, -5, -6}) {
            Optional<Vec3> candidate = validateSpot(level, new Vec3(target.x, base.getY() + dy, target.z));
            if (candidate.isPresent()) return candidate;
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos shifted = base.relative(dir);
            for (int dy : new int[]{0, 1, -1}) {
                Optional<Vec3> candidate = validateSpot(level, Vec3.atBottomCenterOf(shifted.offset(0, dy, 0)));
                if (candidate.isPresent()) return candidate;
            }
        }
        return Optional.empty();
    }

    /**
     * Shatters the watch straight into the "Future Rabbit" mental pollution state (triggered either
     * by the manifested companion taking fatal damage or by Stage VI Revive Armor saving the owner).
     */
    public static void shatterWatchIntoFuture(ServerPlayer owner, boolean fromReviveArmor) {
        CompanionRecord rec = record(owner);
        if (rec.whiteRabbitSlain()) return;
        cancelHug(owner);
        // active() drops dying entities. Take ownership first so even a direct die()
        // (zero health, before removal) flushes equipment and discards the body.
        WonderlandCompanion existing = ACTIVE.remove(owner.getUUID());
        boolean wasEmbodied = rec.embodiedAsRabbit();
        if (existing != null && !existing.isRemoved()) {
            existing.saveEquipmentToRecord(rec);
            existing.saveCuriosToRecord(rec);
            existing.smoke(28);
            existing.discard();
        }
        int baseCooldown = WonderlandConfig.COMPANION_REWIND_COOLDOWN.get();
        rec.triggerRewind(baseCooldown);
        SevenCursesWatch.restoreFromOneHpMode(owner, rec, !fromReviveArmor);
        commitChanges(owner);
        if (wasEmbodied) {
            dev.twilightwonderland.timestop.TimeStopSystem.endForOwner(owner);
            CompanionNetwork.broadcastRabbitBody(owner, false);
        }

        owner.playNotifySound(SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 0.45F, 0.65F);
        owner.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 0.55F);
    }

    public static void rewindFromLethalDamage(WonderlandCompanion companion) {
        ServerPlayer owner = companion.resolveOwner();
        if (owner != null && ACTIVE.get(owner.getUUID()) == companion) {
            // Shatter owns the final equipment snapshot and detaches the original entity once.
            shatterWatchIntoFuture(owner, false);
            return;
        }
        companion.smoke(28);
        companion.ownerId().ifPresent(id -> ACTIVE.remove(id, companion));
        companion.discard();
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
        commitChanges(player);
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
                || mirror.getBoolean("WhiteRabbitSlain") != rec.whiteRabbitSlain()
                || Math.abs(mirror.getFloat("Health") - rec.health()) > 0.01F
                || mirror.getInt("UsedSlots") != rec.occupiedSlots()
                || mirror.getInt("RewindTicks") != rec.rewindTicks()
                || mirror.getInt("SedationTicks") != rec.sedationTicks()
                || mirror.getBoolean("Manifested") != rec.manifested()
                || mirror.getBoolean("Embodied") != rec.embodiedAsRabbit()
                || mirror.getInt("ProgMask") != rec.progressMask()
                || mirror.getInt("Bond") != rec.bond()
                || mirror.getInt("ArchiveMask") != rec.archiveMask();
        if (!changed) return false;
        mirror.putString("Task", rec.taskId().toString());
        mirror.putBoolean("WhiteRabbitSlain", rec.whiteRabbitSlain());
        mirror.putFloat("Health", rec.health());
        mirror.putInt("UsedSlots", rec.occupiedSlots());
        mirror.putInt("RewindTicks", rec.rewindTicks());
        mirror.putInt("SedationTicks", rec.sedationTicks());
        mirror.putBoolean("Manifested", rec.manifested());
        mirror.putBoolean("Embodied", rec.embodiedAsRabbit());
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

    private static boolean isFinitePosition(Vec3 pos) {
        return Double.isFinite(pos.x) && Double.isFinite(pos.y) && Double.isFinite(pos.z);
    }

    public static Optional<Vec3> validateSpot(Level level, Vec3 pos) {
        if (!isFinitePosition(pos)) return Optional.empty();
        BlockPos feet = BlockPos.containing(pos);
        if (!level.getWorldBorder().isWithinBounds(feet)
                || feet.getY() <= level.getMinBuildHeight()
                || feet.getY() + 2 >= level.getMaxBuildHeight()) {
            return Optional.empty();
        }
        Vec3 centered = new Vec3(pos.x, feet.getY(), pos.z);
        AABB box = new AABB(centered.x - 0.3, centered.y, centered.z - 0.3,
                centered.x + 0.3, centered.y + 1.82, centered.z + 0.3);
        if (!level.hasChunksAt(BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            return Optional.empty();
        }
        BlockPos support = feet.below();
        BlockState floor = level.getBlockState(support);
        if (!floor.isFaceSturdy(level, support, Direction.UP)
                || hazardous(floor) || hazardous(level.getBlockState(feet)) || hazardous(level.getBlockState(feet.above()))
                || !level.getFluidState(feet).isEmpty()
                || !level.getFluidState(feet.above()).isEmpty()) {
            return Optional.empty();
        }
        return level.noCollision(box) ? Optional.of(centered) : Optional.empty();
    }

    private static boolean hazardous(BlockState state) {
        return state.is(BlockTags.FIRE) || CampfireBlock.isLitCampfire(state) || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.CACTUS) || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.WITHER_ROSE) || state.is(Blocks.POINTED_DRIPSTONE);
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
        if (dev.twilightwonderland.morrow.Morrow.in(player.level())) return false;
        CompanionRecord rec = record(player);
        if (!rec.rewinding() || !WonderlandConfig.FUTURE_LEAK_ENABLED.get() || rec.pastWatchSilencing()) {
            return false;
        }
        if (player.isCreative() || player.isSpectator() || !player.isAlive()) return false;

        boolean sedated = rec.sedated();
        int nextSen = PlayerSen.get(player) - 3;
        PlayerSen.set(player, nextSen);
        player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, sedated ? 35 : 55, 0, true, false, true));
        var pulse = dev.twilightwonderland.sound.WonderlandSounds.CHEST_CLOCK_PULSE.isPresent()
                ? dev.twilightwonderland.sound.WonderlandSounds.CHEST_CLOCK_PULSE.get()
                : SoundEvents.WARDEN_HEARTBEAT;
        player.playNotifySound(pulse, SoundSource.HOSTILE, sedated ? 0.35F : 0.62F, 0.88F);
        if (!sedated && player.getRandom().nextFloat() < 0.38F
                && dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()) {
            player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.get(),
                    SoundSource.HOSTILE, 0.34F, 0.94F);
        }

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

        // No ambient chat/action-bar spam on every meltdown pulse: particles, sound design and
        // status effects already carry the corruption without interrupting the player.
        return true;
    }

    private static void triggerPhantomSound(ServerPlayer player) {
        if (player.isCreative() || player.isSpectator() || !player.isAlive()) return;
        SoundEvent sound = PHANTOM_SOUNDS[player.getRandom().nextInt(PHANTOM_SOUNDS.length)];
        float pitch = 0.65F + player.getRandom().nextFloat() * 0.45F;
        player.playNotifySound(sound, SoundSource.AMBIENT, 0.38F, pitch);
    }

    public static void tick(ServerPlayer player) {
        CompanionRecord rec = record(player);
        RabbitBodyWatchBridge.refresh(player);
        rec.tickAuxiliary();
        if (player.tickCount % 40 == 0 && !rec.morrowKeyGranted() && rec.bond() >= CompanionRecord.CALIBRATION_LV2) {
            grantMorrowKey(player, rec);
            if (rec.morrowKeyGranted()) writeSnapshot(player);
        }

        PendingHug hug = PENDING_HUGS.get(player);
        if (hug != null) tickHug(player, rec, hug);

        if (rec.rewinding()) {
            boolean cleanBeforeFinish = rec.rewindSurvivedClean();
            if (rec.tickRewind()) {
                int newTier = cleanBeforeFinish ? rec.addBond(8) : -1;
                commitChanges(player);
                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.75F, 1.45F);
                if (cleanBeforeFinish) {
                    // A recovery timer finishing must not hijack the player's screen: bubble only if
                    // she is somehow out beside them, otherwise stay silent.
                    CompanionSync.sendRabbitBubble(player, null, Component.translatable(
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
        if (!rec.rewinding()) syncAllCharms(player, rec);

        WonderlandCompanion companion = active(player);
        if (companion != null && companion.level() != player.serverLevel()) {
            handleLevelMismatch(player, rec, companion);
        } else if (companion == null && rec.manifested() && !rec.embodiedAsRabbit()
                && !rec.rewinding() && player.isAlive() && !player.isSpectator()) {
            findSafeSpotNear(player).ifPresent(spot -> spawnAt(player, rec, spot));
            publishWatchState(player, rec);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerDied(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
            cancelHug(player);
            CompanionRecord rec = record(player);
            if (rec.rewinding()) {
                rec.markRewindDeath();
                commitChanges(player);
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
        oldCompanion.saveEquipmentToRecord(rec);
        oldCompanion.saveCuriosToRecord(rec);
        ACTIVE.remove(player.getUUID(), oldCompanion);
        boolean wasInFork = oldCompanion.level() instanceof ForkLevel;
        oldCompanion.discard();

        if (CompanionTasks.byId(rec.taskId()).followsOwner() && player.isAlive() && !player.isSpectator()) {
            Optional<Vec3> spot = findSafeSpotNear(player);
            if (spot.isPresent()) {
                WonderlandCompanion fresh = spawnAt(player, rec, spot.get());
                if (fresh != null) {
                    fresh.smoke(10);
                    commitChanges(player);
                    return;
                }
            }
            commitChanges(player);
        } else if (wasInFork) {
            rec.setManifested(false);
            commitChanges(player);
        } else {
            rec.setManifested(false);
            commitChanges(player);
        }
    }

    @SubscribeEvent
    public static void entityLeft(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof WonderlandCompanion companion) {
            companion.ownerId().ifPresent(id -> {
                if (ACTIVE.remove(id, companion)) {
                    ServerPlayer owner = companion.resolveOwner();
                    if (owner != null) publishWatchState(owner);
                }
            });
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        // Timers keep changing even when the rabbit is absent or the watch is rewinding.
        PENDING_HUGS.remove(player);
        writeSnapshot(player);
        WonderlandCompanion companion = ACTIVE.remove(player.getUUID());
        if (companion != null && companion.isAlive()) {
            companion.discard();
        }
        forgetRecord(player);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            WATCH_STATES.remove(player);
            onContractEquipmentChanged(player);
            CompanionNetwork.broadcastRabbitBody(player, record(player).embodiedAsRabbit());
        }
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            WATCH_STATES.remove(player);
            CompanionRecord rec = record(player);
            publishWatchState(player, rec);
            CompanionNetwork.broadcastRabbitBody(player, rec.embodiedAsRabbit());
        }
    }

    @SubscribeEvent
    public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            cancelHug(player);
            CompanionNetwork.broadcastRabbitBody(player, record(player).embodiedAsRabbit());
        }
    }

    @SubscribeEvent
    public static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer tracker
                && event.getTarget() instanceof ServerPlayer target) {
            CompanionNetwork.sendRabbitBodyTo(tracker, target.getUUID(), record(target).embodiedAsRabbit());
        }
    }

    @SubscribeEvent
    public static void onCurioChanged(CurioChangeEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Item charm = WonderlandItems.RABBIT_CHARM.get();
        if (event.getFrom().is(charm) != event.getTo().is(charm)) {
            onContractEquipmentChanged(player);
        }
    }

    @SubscribeEvent
    public static void onCuriosSlotModifiersUpdated(SlotModifiersUpdatedEvent event) {
        if (event.getEntity() instanceof WonderlandCompanion companion && !companion.level().isClientSide()) {
            ServerPlayer owner = companion.resolveOwner();
            if (owner != null) {
                companion.saveCuriosToRecord(record(owner));
                commitChanges(owner);
                if (owner.containerMenu instanceof CompanionMenu menu && menu.tab() == CompanionMenu.TAB_CURIOS) {
                    CompanionMenus.openCompanionScreen(owner, companion, CompanionMenu.TAB_CURIOS, menu.curiosPage());
                }
            }
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        ACTIVE.clear();
        CACHE.clear();
        WATCH_STATES.clear();
        PENDING_HUGS.clear();
    }

    private CompanionVessel() {}
}
