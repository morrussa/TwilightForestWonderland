package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.isolation.ForkLevel;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.messenger.MessengerResources;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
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
 * Server-authoritative Soul-Vessel manager for the Zero-Hour / Future Rabbit watch & companion.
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

        // If she previously mutated into "去往未来的白兔", bring it up on reunion so the player can seal the leak!
        if (WonderlandConfig.FUTURE_LEAK_ENABLED.get() && rec.shouldOfferFutureDialogue()) {
            offerFutureLeakDialogue(player, companion);
        }
        return companion;
    }

    public static void offerFutureLeakDialogue(ServerPlayer player, @Nullable WonderlandCompanion companion) {
        CompanionRecord rec = record(player);
        if (!rec.futureIncidentSeen()) {
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.future_leak_not_seen")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        rec.setFutureDialoguePrompted(true);
        saveRecord(player);
        if (companion != null) companion.gestureTalk(80);
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.7F, 0.85F);

        player.sendSystemMessage(Component.translatable("entity.twilight_wonderland.alice_companion")
                .withStyle(ChatFormatting.LIGHT_PURPLE)
                .append(Component.literal("：").withStyle(ChatFormatting.GRAY))
                .append(Component.translatable("dialogue.twilight_wonderland.companion.future_apology")
                        .withStyle(ChatFormatting.WHITE)));

        Component sealChoice = Component.translatable("dialogue.twilight_wonderland.companion.choice_seal")
                .withStyle(Style.EMPTY
                        .withColor(ChatFormatting.AQUA)
                        .withUnderlined(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/wonderland watch seal"))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                Component.translatable("dialogue.twilight_wonderland.companion.choice_seal_hover"))));

        Component keepChoice = Component.translatable("dialogue.twilight_wonderland.companion.choice_keep")
                .withStyle(Style.EMPTY
                        .withColor(ChatFormatting.GRAY)
                        .withUnderlined(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/wonderland watch keep"))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                Component.translatable("dialogue.twilight_wonderland.companion.choice_keep_hover"))));

        player.sendSystemMessage(Component.literal("  ").append(sealChoice).append(Component.literal("    ")).append(keepChoice));
    }

    public static boolean setFutureLeakSealed(ServerPlayer player, boolean sealed) {
        CompanionRecord rec = record(player);
        if (!rec.futureIncidentSeen() && !player.hasPermissions(2)) {
            player.sendSystemMessage(Component.translatable("message.twilight_wonderland.future_leak_not_seen")
                    .withStyle(ChatFormatting.GRAY));
            return false;
        }
        boolean firstChoice = !rec.futureLeakSealed() && sealed;
        rec.setFutureLeakSealed(sealed);
        int newTier = firstChoice ? rec.addBond(8) : -1;
        saveRecord(player);
        WonderlandCompanion companion = active(player);
        if (companion != null) companion.gestureTalk(45);
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.65F, sealed ? 1.4F : 0.8F);
        player.sendSystemMessage(Component.translatable(sealed
                ? "message.twilight_wonderland.future_leak_sealed"
                : "message.twilight_wonderland.future_leak_kept")
                .withStyle(sealed ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.DARK_RED));
        if (newTier > 0) {
            CompanionIntimacy.announceCovenantRankUp(player, companion, newTier);
        }
        return true;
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
        companion.smoke(28);
        companion.ownerId().ifPresent(id -> ACTIVE.remove(id, companion));
        if (owner != null) {
            CompanionRecord rec = record(owner);
            int baseCooldown = WonderlandConfig.COMPANION_REWIND_COOLDOWN.get();
            // Stage VI blessing shortens non-first recovery slightly, or keeps full configured 10-minute mutation
            rec.triggerRewind(baseCooldown);
            saveRecord(owner);
            owner.playNotifySound(SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 0.45F, 0.65F);
            owner.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 0.55F);
            int mins = Math.max(1, (baseCooldown + 1199) / 1200);
            owner.sendSystemMessage(Component.translatable(
                    "message.twilight_wonderland.companion_rewound", mins)
                    .withStyle(ChatFormatting.DARK_RED));
        }
        companion.discard();
    }

    public static boolean syncCharmStack(ItemStack stack, CompanionRecord rec) {
        if (stack.isEmpty() || !stack.is(WonderlandItems.RABBIT_CHARM.get())) return false;
        CompoundTag mirror = stack.getOrCreateTagElement(CHARM_MIRROR_TAG);
        boolean changed = !rec.taskId().toString().equals(mirror.getString("Task"))
                || Math.abs(mirror.getFloat("Health") - rec.health()) > 0.01F
                || mirror.getInt("UsedSlots") != rec.occupiedSlots()
                || mirror.getInt("RewindTicks") != rec.rewindTicks()
                || mirror.getBoolean("Manifested") != rec.manifested()
                || mirror.getInt("ProgMask") != rec.progressMask()
                || mirror.getInt("Bond") != rec.bond()
                || mirror.getInt("ArchiveMask") != rec.archiveMask()
                || mirror.getBoolean("FutureSealed") != rec.futureLeakSealed();
        if (!changed) return false;
        mirror.putString("Task", rec.taskId().toString());
        mirror.putFloat("Health", rec.health());
        mirror.putInt("UsedSlots", rec.occupiedSlots());
        mirror.putInt("RewindTicks", rec.rewindTicks());
        mirror.putBoolean("Manifested", rec.manifested());
        mirror.putInt("ProgMask", rec.progressMask());
        mirror.putInt("Bond", rec.bond());
        mirror.putInt("ArchiveMask", rec.archiveMask());
        mirror.putBoolean("FutureSealed", rec.futureLeakSealed());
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

    /** Applies one eldritch "Future Leak" pulse if enabled in config and not sealed by the player. */
    public static boolean tryApplyFutureLeakPulse(ServerPlayer player) {
        CompanionRecord rec = record(player);
        if (!rec.rewinding() || rec.futureLeakSealed() || !WonderlandConfig.FUTURE_LEAK_ENABLED.get()) {
            return false;
        }
        if (player.isCreative() || player.isSpectator() || !player.isAlive()) return false;
        PlayerSen.set(player, PlayerSen.get(player) - 3);
        player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 65, 0, true, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 80, 0, true, false, true));
        player.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 0.55F, 0.75F);
        player.displayClientMessage(Component.translatable("message.twilight_wonderland.future_leak_pulse")
                .withStyle(ChatFormatting.DARK_RED), true);
        return true;
    }

    @SubscribeEvent
    public static void playerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player instanceof FakePlayer) {
            return;
        }
        CompanionRecord rec = record(player);
        if (rec.rewinding()) {
            if (rec.tickRewind()) {
                saveRecord(player);
                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.75F, 1.45F);
                player.sendSystemMessage(Component.translatable("message.twilight_wonderland.companion_rewind_ready")
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
            } else if (player.tickCount % 20 == 0) {
                // Keep tooltip countdown & Curio visual state synced once per second
                syncAllCharms(player, rec);
                if (player.tickCount % 200 == 0 && SevenCursesWatch.isEquipped(player)) {
                    tryApplyFutureLeakPulse(player);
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
