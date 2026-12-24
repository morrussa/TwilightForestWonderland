package dev.twilightwonderland.lake;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.companion.CompanionNetwork;
import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.companion.CompanionSync;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.sen.PlayerSen;
import dev.twilightwonderland.sound.WonderlandSounds;
import dev.twilightwonderland.worldgen.SunkenSanctumStructure;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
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
 * Server-authoritative personal encounter scheduler for the Past Rabbit ("过去兔 / 海兔子", 23:59):
 * - Spawns a strictly per-player transient {@link PastRabbitEntity} inside a lighthouse-free
 *   Sunken Ward-115 Sanctum sub-floor vault whenever the player evades Zero-Hour White Rabbit's watch.
 * - Silently dissolves her if White Rabbit is summoned into the room.
 * - Delivers the chilling delayed White Rabbit applause (+15 calibration, -25 SEN) if the player
 *   chooses to slay the mute Past Rabbit.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class PastRabbitEncounters {
    private static final String SLAY_APPLAUSE_AT = "pastRabbitApplauseAt";
    private static final String STRANGLE_WHISPER_AT = "pastRabbitStrangleWhisperAt";
    private static final String STRANGLE_VOICE_AT = "pastRabbitStrangleVoiceAt";
    private static final Map<UUID, PastRabbitEntity> ACTIVE = new HashMap<>();

    public static void tick(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator()) {
            dissolveFor(player.getUUID());
            return;
        }
        CompanionRecord rec = CompanionVessel.record(player);
        // 23:59 is a different keeper. She can still be found, but a dead 00:00 cannot answer.
        if (!rec.whiteRabbitSlain()) {
            tickDelayedSlayApplause(player);
            tickDelayedStrangleAftermath(player);
        }

        if (player.tickCount % 20 != 0) return;

        boolean whiteManifested = CompanionVessel.active(player) != null;
        boolean anchorEquipped = AbyssalAnchorCharmItem.isEquipped(player);
        int sen = PlayerSen.get(player);
        int lowThreshold = WonderlandConfig.LOW_SEN_THRESHOLD.get();

        Optional<SunkenSanctumStructure.SanctumVault> vault = WonderlandLevels.isWonderland(player.serverLevel())
                ? SunkenSanctumStructure.findVaultAt(player.serverLevel(), player.position())
                : Optional.empty();
        boolean inVault = vault.isPresent();

        boolean conditionHeld = PastRabbitLogic.canManifestForPlayer(
                true,
                whiteManifested,
                rec.pastRabbitSlain(),
                rec.sedated(),
                rec.rewinding(),
                rec.embodiedAsRabbit(),
                anchorEquipped,
                sen,
                lowThreshold);

        PastRabbitEntity existing = active(player.getUUID());
        if (existing != null) {
            // Pinned, corpse and dissolving bodies own their own lifecycle. A slain Past Rabbit
            // must remain until she has been looted (or ignored) and has left every viewer's sight;
            // the generic vault/White-Rabbit dissolve rules must never erase her mid-scene.
            if (existing.isStrangling() || existing.isCorpse() || existing.dissolving()
                    || existing.poseState() == PastRabbitEntity.POSE_SLAIN_CORPSE) {
                return;
            }
            boolean ownerAvailable = existing.level() == player.level()
                    && existing.distanceToSqr(player) <= 28.0D * 28.0D;
            if (PastRabbitLogic.shouldDissolve(
                    existing.debugSummoned(),
                    whiteManifested,
                    rec.pastRabbitSlain(),
                    ownerAvailable,
                    inVault,
                    // The scene's SEN reward can itself lift the ballast manifestation condition.
                    conditionHeld || existing.inBondScene())) {
                existing.beginSilentDissolve();
            }
            return;
        }

        if (player.isCreative()) return;
        if (!inVault) return;
        if (!PastRabbitLogic.canManifestForPlayer(
                true,
                whiteManifested,
                rec.pastRabbitSlain(),
                rec.sedated(),
                rec.rewinding(),
                rec.embodiedAsRabbit(),
                anchorEquipped,
                sen,
                lowThreshold)) {
            return;
        }

        SunkenSanctumStructure.SanctumVault v = vault.get();
        spawnPersonal(player, v.seatPos(), v.awayYaw(), false);
    }

    /** Called when the Zero-Hour White Rabbit manifests in the world — immediately dissolves any active Past Rabbit. */
    public static void onWhiteRabbitManifested(ServerPlayer player) {
        PastRabbitEntity existing = active(player.getUUID());
        if (existing != null) {
            existing.beginSilentDissolve();
        }
    }

    /**
     * Records the vessel-hijack strangulation of Past Rabbit and schedules the two-stage aftermath:
     * 1) ~3s post-cinematic cold realization whisper ("you only meant to touch her...")
     * 2) 4s later, White Rabbit's resonance from inside the player's own chest/throat (-35 SEN, +20 bond).
     */
    public static void onPastRabbitStrangledInVessel(ServerPlayer player) {
        CompanionRecord rec = CompanionVessel.record(player);
        rec.setPastRabbitMet(true);
        rec.setPastRabbitEmbodiedSeen(true);
        rec.setPastRabbitSlain(true);
        rec.setPastRabbitStrangledInVessel(true);
        rec.setPastRabbitStrangleConfrontStep(0);
        rec.setPastRabbitConfronted(true);
        CompanionVessel.commitChanges(player);

        long now = player.serverLevel().getGameTime();
        var data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        data.remove(SLAY_APPLAUSE_AT);
        data.putLong(STRANGLE_WHISPER_AT, now + PastRabbitLogic.STRANGLE_WHISPER_DELAY_TICKS);
        data.putLong(STRANGLE_VOICE_AT, now + PastRabbitLogic.STRANGLE_VOICE_DELAY_TICKS);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
    }

    private static void tickDelayedStrangleAftermath(ServerPlayer player) {
        var data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        long now = player.serverLevel().getGameTime();
        boolean dirty = false;

        if (data.contains(STRANGLE_WHISPER_AT) && now >= data.getLong(STRANGLE_WHISPER_AT)) {
            data.remove(STRANGLE_WHISPER_AT);
            dirty = true;
            // The player's own shaken inner voice answers in the fixed whisper strip: non-modal and
            // short-lived, so the post-cinematic scene keeps playing unobstructed.
            CompanionNetwork.sendRabbitWhisper(player, CompanionNetwork.DialogueSpeaker.INNER_VOICE,
                    Component.translatable("message.twilight_wonderland.past_rabbit.strangle_aftermath_self")
                            .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }

        if (data.contains(STRANGLE_VOICE_AT) && now >= data.getLong(STRANGLE_VOICE_AT)) {
            data.remove(STRANGLE_VOICE_AT);
            dirty = true;

            CompanionRecord rec = CompanionVessel.record(player);
            int newTier = rec.addBond(PastRabbitLogic.STRANGLE_BOND_GAIN);
            CompanionVessel.commitChanges(player);
            PlayerSen.set(player, Math.max(0, PlayerSen.get(player) - PastRabbitLogic.STRANGLE_SEN_DROP));

            if (WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()) {
                player.playNotifySound(WonderlandSounds.RABBIT_GIGGLE_EERIE.get(), SoundSource.PLAYERS, 0.56F, 0.90F);
            }
            if (WonderlandSounds.CHEST_CLOCK_PULSE.isPresent()) {
                player.playNotifySound(WonderlandSounds.CHEST_CLOCK_PULSE.get(), SoundSource.PLAYERS, 0.80F, 0.86F);
            }
            if (WonderlandSounds.RABBIT_BREATH.isPresent()) {
                player.playNotifySound(WonderlandSounds.RABBIT_BREATH.get(), SoundSource.PLAYERS, 0.54F, 0.94F);
            }

            // Her voice comes from the hijacked chest: it answers in the watch-whisper strip,
            // never in Minecraft's chat feed and never as a modal box over the scene.
            CompanionNetwork.sendRabbitWhisper(player, CompanionNetwork.DialogueSpeaker.WHITE_RABBIT,
                    Component.translatable("dialogue.twilight_wonderland.companion.past_strangled_resonance")
                            .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
            if (newTier > 0) {
                CompanionSync.announceCalibrationRankUp(player, CompanionVessel.active(player), newTier);
            }
        }

        if (dirty) {
            player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
        }
    }

    /** Records the slaying of the Past Rabbit and schedules White Rabbit's eerie 4-second delayed applause. */
    public static void onPastRabbitSlain(ServerPlayer player) {
        CompanionRecord rec = CompanionVessel.record(player);
        rec.setPastRabbitMet(true);
        rec.setPastRabbitSlain(true);
        rec.setPastRabbitConfronted(true);
        CompanionVessel.commitChanges(player);
        if (rec.whiteRabbitSlain()) return;

        var data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        data.putLong(SLAY_APPLAUSE_AT, player.serverLevel().getGameTime() + PastRabbitLogic.SLAY_APPLAUSE_DELAY_TICKS);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
    }

    private static void tickDelayedSlayApplause(ServerPlayer player) {
        var data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        if (!data.contains(SLAY_APPLAUSE_AT)) return;
        long triggerAt = data.getLong(SLAY_APPLAUSE_AT);
        if (player.serverLevel().getGameTime() < triggerAt) return;

        data.remove(SLAY_APPLAUSE_AT);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, data);

        CompanionRecord rec = CompanionVessel.record(player);
        int newTier = rec.addBond(PastRabbitLogic.SLAY_BOND_GAIN);
        CompanionVessel.commitChanges(player);
        PlayerSen.set(player, Math.max(0, PlayerSen.get(player) - PastRabbitLogic.SLAY_SEN_DROP));

        if (WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()) {
            player.playNotifySound(WonderlandSounds.RABBIT_GIGGLE_EERIE.get(), SoundSource.NEUTRAL, 0.52F, 0.94F);
        }
        if (WonderlandSounds.CHEST_CLOCK_PULSE.isPresent()) {
            player.playNotifySound(WonderlandSounds.CHEST_CLOCK_PULSE.get(), SoundSource.PLAYERS, 0.70F, 0.90F);
        }
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.30F, 0.72F);

        CompanionNetwork.sendRabbitWhisper(player, CompanionNetwork.DialogueSpeaker.WHITE_RABBIT,
                Component.translatable("dialogue.twilight_wonderland.companion.past_slain_applause")
                        .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
        if (newTier > 0) {
            CompanionSync.announceCalibrationRankUp(player, CompanionVessel.active(player), newTier);
        }
    }

    @Nullable
    public static PastRabbitEntity spawnPersonal(ServerPlayer player, Vec3 pos, float awayYaw, boolean debugSummoned) {
        dissolveFor(player.getUUID());
        ServerLevel level = player.serverLevel();
        PastRabbitEntity entity = WonderlandLakeContent.PAST_RABBIT.get().create(level);
        if (entity == null) return null;
        entity.moveTo(pos.x, pos.y, pos.z, awayYaw, 0.0F);
        entity.bind(player, awayYaw, debugSummoned);
        if (!level.addFreshEntity(entity)) return null;
        ACTIVE.put(player.getUUID(), entity);
        return entity;
    }

    @Nullable
    public static PastRabbitEntity active(UUID playerId) {
        PastRabbitEntity entity = ACTIVE.get(playerId);
        if (entity != null && (!entity.isAlive() || entity.isRemoved())) {
            ACTIVE.remove(playerId, entity);
            return null;
        }
        return entity;
    }

    private static void dissolveFor(UUID playerId) {
        PastRabbitEntity entity = ACTIVE.remove(playerId);
        if (entity != null && entity.isAlive() && !entity.isRemoved()) {
            entity.discard();
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof PastRabbitEntity rabbit) {
            rabbit.recipientId().ifPresent(id -> ACTIVE.remove(id, rabbit));
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        dissolveFor(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        dissolveFor(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE.clear();
    }

    @SubscribeEvent
    public static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wonderland")
                .then(Commands.literal("pastrabbit").requires(src -> src.hasPermission(2))
                        .then(Commands.literal("summon").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            Vec3 forward = Vec3.directionFromRotation(0.0F, player.getYRot());
                            Vec3 spot = player.position().add(forward.scale(3.0D));
                            // Spawn facing AWAY from the player (same yaw as player look) for authentic silhouette reveal
                            PastRabbitEntity spawned = spawnPersonal(player, spot, player.getYRot(), true);
                            if (spawned == null) return 0;
                            player.sendSystemMessage(Component.translatable("message.twilight_wonderland.past_rabbit.debug_summoned")
                                    .withStyle(ChatFormatting.DARK_AQUA));
                            return 1;
                        }))
                        .then(Commands.literal("reset").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            dissolveFor(player.getUUID());
                            PastRabbitNetwork.sendAbortStrangle(player);
                            CompanionRecord rec = CompanionVessel.record(player);
                            rec.resetPastRabbitState();
                            CompanionVessel.commitChanges(player);
                            var data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
                            data.remove(SLAY_APPLAUSE_AT);
                            data.remove(STRANGLE_WHISPER_AT);
                            data.remove(STRANGLE_VOICE_AT);
                            player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
                            player.sendSystemMessage(Component.translatable("message.twilight_wonderland.past_rabbit.debug_reset")
                                    .withStyle(ChatFormatting.GRAY));
                            return 1;
                        }))
                        .then(Commands.literal("strangle_test").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            CompanionVessel.setRabbitBodyDirectly(player, true);
                            Vec3 forward = Vec3.directionFromRotation(0.0F, player.getYRot());
                            Vec3 spot = player.position().add(forward.scale(2.0D));
                            PastRabbitEntity spawned = spawnPersonal(player, spot, player.getYRot() + 180.0F, true);
                            if (spawned == null) return 0;
                            if (!spawned.beginVesselStrangle(player, ItemStack.EMPTY)) return 0;
                            return 1;
                        }))
                        .then(Commands.literal("status").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            CompanionRecord rec = CompanionVessel.record(player);
                            player.sendSystemMessage(Component.literal(
                                    "PastRabbit [met=" + rec.pastRabbitMet()
                                            + ", slain=" + rec.pastRabbitSlain()
                                            + ", strangledInVessel=" + rec.pastRabbitStrangledInVessel()
                                            + ", strangleConfrontStep=" + rec.pastRabbitStrangleConfrontStep()
                                            + ", embodiedSeen=" + rec.pastRabbitEmbodiedSeen()
                                            + ", watchClaimed=" + rec.pastWatchClaimed()
                                            + ", confronted=" + rec.pastRabbitConfronted()
                                            + ", muteTicks=" + rec.pastWatchMuteTicks() + "]")
                                    .withStyle(ChatFormatting.AQUA));
                            return 1;
                        }))));
    }

    private PastRabbitEncounters() {}
}
