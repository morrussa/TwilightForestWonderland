package dev.twilightwonderland.companion;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.hallucination.HallucinationState;
import dev.twilightwonderland.messenger.MessengerLifecycle;
import dev.twilightwonderland.messenger.MessengerResources;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import dev.twilightwonderland.narrative.WonderlandBiomeWhispers;
import dev.twilightwonderland.narrative.WonderlandItemLore;
import dev.twilightwonderland.scale.PlayerScaleState;
import io.netty.buffer.Unpooled;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CompanionSystemTest {
    @Test
    void morrowKeyIsPersonalAndOnlyEarnedOnceEvenAcrossLegacyReloads() {
        var data = new CompoundTag();
        data.putInt("Bond", 39);
        data.putBoolean("TeleportWatchGranted", true);
        var rec = CompanionRecord.load(data);
        assertFalse(rec.claimMorrowKeyGrant());
        assertFalse(rec.morrowKeyGranted());
        rec.addBond(1);
        assertTrue(rec.claimMorrowKeyGrant());
        rec.setBond(0);
        var reloaded = CompanionRecord.load(rec.save());
        assertTrue(reloaded.morrowKeyGranted());
        reloaded.setBond(100);
        assertFalse(reloaded.claimMorrowKeyGrant());
        data.putInt("Bond", 75);
        assertTrue(CompanionRecord.load(data).claimMorrowKeyGrant());
    }

    @Test
    void packagedModelsAnimationsAndNewItemAssetsAreComplete() throws Exception {
        assertTrue(MessengerResources.packaged(), "Both maiden and beast geo/png/animation resources must be packaged");
        assertNotNull(CompanionSystemTest.class.getResource(
                "/assets/twilight_wonderland/textures/item/rabbit_charm_future.png"));
        assertNotNull(CompanionSystemTest.class.getResource(
                "/assets/twilight_wonderland/textures/item/rabbit_charm_future.png.mcmeta"));
        assertNotNull(CompanionSystemTest.class.getResource(
                "/assets/twilight_wonderland/models/item/rabbit_charm_future.json"));
        // New 3D Blockbench Sedative Syringe & Twin Mushroom Charm assets
        assertNotNull(CompanionSystemTest.class.getResource(
                "/assets/twilight_wonderland/models/item/sedative_syringe.json"));
        assertNotNull(CompanionSystemTest.class.getResource(
                "/assets/twilight_wonderland/textures/item/sedative_syringe.png"));
        assertNotNull(CompanionSystemTest.class.getResource(
                "/assets/twilight_wonderland/models/item/mushroom_charm.json"));
        assertNotNull(CompanionSystemTest.class.getResource(
                "/assets/twilight_wonderland/textures/item/mushroom_charm.png"));
        assertNotNull(CompanionSystemTest.class.getResource(
                "/data/curios/tags/items/necklace.json"));
        assertNotNull(CompanionSystemTest.class.getResource(
                "/data/twilight_wonderland/recipes/sedative_syringe.json"));
        assertNotNull(CompanionSystemTest.class.getResource(
                "/data/twilight_wonderland/recipes/mushroom_charm.json"));
        // White Rabbit's Pocket Watch assets & calibration-locked recipe
        assertNotNull(CompanionSystemTest.class.getResource(
                "/assets/twilight_wonderland/textures/item/rabbit_pocket_watch.png"));
        assertNotNull(CompanionSystemTest.class.getResource(
                "/assets/twilight_wonderland/models/item/rabbit_pocket_watch.json"));
        assertNotNull(CompanionSystemTest.class.getResource(
                "/data/twilight_wonderland/recipes/rabbit_pocket_watch.json"));
        assertNotNull(CompanionSystemTest.class.getResource(
                "/assets/twilight_wonderland/models/item/future_sugar.json"));
        assertNotNull(CompanionSystemTest.class.getResource(
                "/data/twilight_wonderland/recipes/future_sugar.json"));

        try (var reader = new InputStreamReader(Objects.requireNonNull(
                CompanionSystemTest.class.getResourceAsStream(
                        "/assets/twilight_wonderland/animations/rabbit_messenger_maiden.animation.json")),
                StandardCharsets.UTF_8)) {
            JsonObject animRoot = JsonParser.parseReader(reader).getAsJsonObject();
            JsonObject anims = animRoot.getAsJsonObject("animations");
            for (String clip : List.of(
                    "idle", "walk", "run", "sit", "talk", "attack", "hurt", "vanish", "blink",
                    "pat", "peek_shy", "happy", "curious", "sleepy",
                    "expr_neutral", "expr_happy", "expr_blush", "expr_flustered")) {
                assertTrue(anims.has("animation.rabbit_messenger." + clip), "Missing clip: " + clip);
            }
        }

        try (var reader = new InputStreamReader(Objects.requireNonNull(
                CompanionSystemTest.class.getResourceAsStream(
                        "/assets/twilight_wonderland/geo/rabbit_messenger_maiden.geo.json")),
                StandardCharsets.UTF_8)) {
            JsonObject geoRoot = JsonParser.parseReader(reader).getAsJsonObject();
            var bones = geoRoot.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
            var boneNames = new java.util.HashSet<String>();
            for (JsonElement el : bones) {
                boneNames.add(el.getAsJsonObject().get("name").getAsString());
            }
            assertTrue(boneNames.contains("Pelvis_Underwear"), "Missing Pelvis_Underwear bone");
            assertTrue(boneNames.contains("Inner_Petticoat_Lining"), "Missing Inner_Petticoat_Lining bone");
            assertTrue(boneNames.contains("BlushCheeks"), "Missing BlushCheeks bone");
            assertTrue(boneNames.contains("FlusteredMark"), "Missing FlusteredMark bone");
            assertFalse(boneNames.contains("HappyEyes"), "HappyEyes overlay must not replace her real eyes");
        }
    }

    @Test
    void peekingUnderSkirtDetectionMatchesLowUpwardGazeOnly() {
        Vec3 rabbitPos = new Vec3(0.0, 64.0, 0.0);
        // Crouched / low-elevation player looking up toward her skirt from ~1.5 blocks away
        Vec3 lowEye = new Vec3(0.0, 64.45, -1.35);
        Vec3 upLook = new Vec3(0.0, 0.42, 1.35).normalize();
        assertTrue(CompanionSync.isPeekingUnderSkirt(lowEye, upLook, -22.0F, rabbitPos, 1.78F, false));

        // Normal standing player looking eye-to-eye should NEVER trigger peeking
        Vec3 standingEye = new Vec3(0.0, 65.62, -1.5);
        Vec3 levelLook = new Vec3(0.0, -0.1, 1.5).normalize();
        assertFalse(CompanionSync.isPeekingUnderSkirt(standingEye, levelLook, 5.0F, rabbitPos, 1.78F, false));

        // Low eye looking away should NOT trigger peeking
        Vec3 awayLook = new Vec3(0.0, 0.5, -1.0).normalize();
        assertFalse(CompanionSync.isPeekingUnderSkirt(lowEye, awayLook, -26.0F, rabbitPos, 1.78F, false));
    }

    @Test
    void companionStrategiesAndCombatStyles() {
        // Focus Small strongly prefers small mobs over bosses
        double smallScoreInFocusSmall = CompanionAI.scoreTarget(false, 25.0, 20.0F, false, false, false, CompanionTargetStrategy.FOCUS_SMALL);
        double bossScoreInFocusSmall = CompanionAI.scoreTarget(true, 16.0, 300.0F, true, true, false, CompanionTargetStrategy.FOCUS_SMALL);
        assertTrue(smallScoreInFocusSmall > bossScoreInFocusSmall, "FOCUS_SMALL must prioritize small mobs over bosses");

        // Focus Boss strongly prefers bosses over small mobs
        double bossScoreInFocusBoss = CompanionAI.scoreTarget(true, 100.0, 250.0F, false, false, false, CompanionTargetStrategy.FOCUS_BOSS);
        double smallScoreInFocusBoss = CompanionAI.scoreTarget(false, 4.0, 20.0F, true, false, false, CompanionTargetStrategy.FOCUS_BOSS);
        assertTrue(bossScoreInFocusBoss > smallScoreInFocusBoss, "FOCUS_BOSS must prioritize bosses over small mobs");

        // Balanced prioritizes immediate attacker on owner over passive distant target
        double attackerScore = CompanionAI.scoreTarget(false, 36.0, 20.0F, true, false, false, CompanionTargetStrategy.BALANCED);
        double bystanderScore = CompanionAI.scoreTarget(false, 36.0, 20.0F, false, false, false, CompanionTargetStrategy.BALANCED);
        assertTrue(attackerScore > bystanderScore);

        // Survival triggers retreat when hurt or facing close boss / crowd
        assertTrue(CompanionAI.shouldRetreatForSurvival(CompanionTargetStrategy.SURVIVAL, 0.55F, 1, false, 7.0));
        assertTrue(CompanionAI.shouldRetreatForSurvival(CompanionTargetStrategy.SURVIVAL, 1.0F, 1, true, 5.0));
        assertFalse(CompanionAI.shouldRetreatForSurvival(CompanionTargetStrategy.SURVIVAL, 0.90F, 1, false, 9.0));
        assertFalse(CompanionAI.shouldRetreatForSurvival(CompanionTargetStrategy.BALANCED, 0.55F, 1, false, 5.0));

        // Serialization round-trip preserves strategy, combat style, and pickup toggle.
        CompanionRecord rec = new CompanionRecord();
        assertEquals(27, CompanionRecord.SATCHEL_SLOTS);
        assertEquals(CompanionTargetStrategy.BALANCED, rec.targetStrategy());
        assertEquals(CompanionCombatStyle.MELEE, rec.combatStyle());
        rec.setTargetStrategy(CompanionTargetStrategy.FOCUS_BOSS);
        rec.setCombatStyle(CompanionCombatStyle.RANGED);
        rec.setPickupEnabled(false);
        CompanionRecord restored = CompanionRecord.load(rec.save());
        assertEquals(CompanionTargetStrategy.FOCUS_BOSS, restored.targetStrategy());
        assertEquals(CompanionCombatStyle.RANGED, restored.combatStyle());
        assertFalse(restored.pickupEnabled());
    }

    @Test
    void pocketWatchGrantAndPermanentLandingUnlockPersistIndependently() {
        CompanionRecord rec = new CompanionRecord();
        assertTrue(rec.claimCommandWatchGrant());
        CompanionRecord signed = CompanionRecord.load(rec.save());
        assertFalse(signed.claimCommandWatchGrant(), "Signing cannot grant another watch after reload");
        assertFalse(signed.hasUnlockedPocketWatch(15), "The starter watch does not unlock precision landing");

        CompanionRecord calibrated = new CompanionRecord();
        calibrated.setBond(14);
        assertFalse(calibrated.unlockPocketWatchLanding(15));
        calibrated.addBond(1);
        assertTrue(calibrated.unlockPocketWatchLanding(15));
        assertFalse(calibrated.unlockPocketWatchLanding(15), "Landing unlock should only be announced once");
        calibrated.setBond(0);
        CompanionRecord restored = CompanionRecord.load(calibrated.save());
        assertTrue(restored.hasUnlockedPocketWatch(100), "The earned unlock survives reload and a threshold change");
        assertTrue(restored.claimCommandWatchGrant(), "Calibration alone never consumes the contract grant");
    }

    @Test
    void legacyCalibrationGiftMigratesAsBothExistingGrantAndPermanentUnlock() {
        CompoundTag legacy = new CompoundTag();
        legacy.putBoolean("TeleportWatchGranted", true);
        CompanionRecord migrated = CompanionRecord.load(legacy);
        assertTrue(migrated.hasUnlockedPocketWatch(15));
        assertFalse(migrated.claimCommandWatchGrant());
        CompoundTag upgradedSave = migrated.save();
        assertFalse(upgradedSave.contains("TeleportWatchGranted"));
        CompanionRecord restored = CompanionRecord.load(upgradedSave);
        assertTrue(restored.hasUnlockedPocketWatch(100));
        assertFalse(restored.claimCommandWatchGrant(), "A previously granted but lost watch is not re-gifted");
    }

    @Test
    void watchPoolSaveMigratesTheKeyWithoutRescalingActualHp() {
        CompoundTag legacy = new CompoundTag();
        legacy.putBoolean("OneHpInit", true);
        legacy.putFloat("WatchTempHp", 11.5F);

        CompanionRecord migrated = CompanionRecord.load(legacy);
        assertTrue(migrated.oneHpInitialized());
        assertEquals(11.5F, migrated.watchBaseHpPool(), 1e-4F);
        CompoundTag saved = migrated.save();
        assertEquals(11.5F, saved.getFloat("WatchBaseHp"), 1e-4F);
        assertEquals(11.5F, CompanionRecord.load(saved).watchBaseHpPool(), 1e-4F);
        assertFalse(saved.contains("WatchTempHp"));
        assertFalse(saved.getBoolean("WatchBaseHpLegacy"));
    }

    @Test
    void watchRequestAndStatePacketsRoundTrip() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            UUID preview = UUID.fromString("a5c40ec4-8a98-43e2-be5a-dbc8e04c1785");
            long requestId = 1L << 42;
            for (var command : CompanionNetwork.WatchCommand.values()) {
                for (var hand : InteractionHand.values()) {
                    var packet = new CompanionNetwork.WatchCommandPacket(command, hand,
                            command == CompanionNetwork.WatchCommand.FOCUS ? preview : null, requestId++);
                    CompanionNetwork.WatchCommandPacket.encode(packet, buf);
                    assertEquals(packet, CompanionNetwork.WatchCommandPacket.decode(buf));
                    assertEquals(0, buf.readableBytes());
                    buf.clear();
                }
            }
            var landing = new CompanionNetwork.TeleportCompanionPacket(12.5, 64.0, -7.25, -requestId);
            CompanionNetwork.TeleportCompanionPacket.encode(landing, buf);
            assertEquals(landing, CompanionNetwork.TeleportCompanionPacket.decode(buf));
            assertEquals(0, buf.readableBytes());
            buf.clear();

            var focus = new CompanionNetwork.FocusState(318, preview, Component.translatable("entity.minecraft.zombie"));
            for (var state : List.of(
                    new CompanionNetwork.SyncWatchStatePacket(true, false, true, false, false, CompanionTasks.GUARD_ID, true, 143.5F, focus),
                    new CompanionNetwork.SyncWatchStatePacket(true, false, true, false, false, CompanionTasks.GUARD_ID, true, 143.5F, null),
                    new CompanionNetwork.SyncWatchStatePacket(true, true, false, false, true, CompanionTasks.IDLE_ID, true, 19.0F, null),
                    new CompanionNetwork.SyncWatchStatePacket(false, true, false, true, false, CompanionTasks.STAY_ID, false, 0.0F, null))) {
                CompanionNetwork.SyncWatchStatePacket.encode(state, buf);
                assertEquals(state, CompanionNetwork.SyncWatchStatePacket.decode(buf));
                assertEquals(0, buf.readableBytes());
                buf.clear();
            }
        } finally {
            buf.release();
        }
    }

    @Test
    void watchCommandResultsOnlyCarryRequestIdAndAcceptance() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (var result : List.of(new CompanionNetwork.WatchCommandResultPacket(Long.MAX_VALUE, true),
                    new CompanionNetwork.WatchCommandResultPacket(Long.MIN_VALUE, false))) {
                CompanionNetwork.WatchCommandResultPacket.encode(result, buf);
                assertEquals(Long.BYTES + 1, buf.readableBytes());
                assertEquals(result, CompanionNetwork.WatchCommandResultPacket.decode(buf));
                assertEquals(0, buf.readableBytes());
                buf.clear();
            }
        } finally {
            buf.release();
        }
    }

    @Test
    void rabbitSpeechPacketsPreserveSpeakerAndLocalizableComponent() {
        var companion = new CompanionNetwork.RabbitSpeechPacket(318,
                UUID.fromString("a5c40ec4-8a98-43e2-be5a-dbc8e04c1785"),
                CompanionNetwork.WhisperSpeaker.COMPANION,
                Component.translatable("dialogue.twilight_wonderland.companion.murmur_high")
                        .withStyle(ChatFormatting.GRAY), 100, false);
        var messenger = new CompanionNetwork.RabbitSpeechPacket(420,
                UUID.fromString("4f4396a3-ad42-4380-9e70-1796d03db2aa"),
                CompanionNetwork.WhisperSpeaker.MESSENGER,
                Component.translatable("dialogue.twilight_wonderland.rabbit.0")
                        .withStyle(ChatFormatting.WHITE), MessengerLifecycle.LINE_TICKS, false);
        var order = new CompanionNetwork.RabbitSpeechPacket(companion.entityId(), companion.entityUuid(),
                CompanionNetwork.WhisperSpeaker.COMPANION,
                Component.translatable("message.twilight_wonderland.companion_order.focus",
                        Component.translatable("entity.minecraft.zombie")).withStyle(ChatFormatting.LIGHT_PURPLE), 60, true);
        var watch = new CompanionNetwork.RabbitSpeechPacket(-1, new UUID(0L, 0L),
                CompanionNetwork.WhisperSpeaker.WATCH,
                Component.translatable("dialogue.twilight_wonderland.companion.past_strangled_resonance")
                        .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC),
                CompanionDialogue.whisperDurationTicks(Component.literal("嘘……")), false);

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            CompanionNetwork.RabbitSpeechPacket.encode(companion, buf);
            CompanionNetwork.RabbitSpeechPacket.encode(messenger, buf);
            CompanionNetwork.RabbitSpeechPacket.encode(order, buf);
            CompanionNetwork.RabbitSpeechPacket.encode(watch, buf);
            for (var expected : List.of(companion, messenger, order, watch)) {
                var decoded = CompanionNetwork.RabbitSpeechPacket.decode(buf);
                assertEquals(expected.entityId(), decoded.entityId());
                assertEquals(expected.entityUuid(), decoded.entityUuid());
                assertEquals(expected.speaker(), decoded.speaker());
                assertEquals(expected.durationTicks(), decoded.durationTicks());
                assertEquals(expected.actionBarFallback(), decoded.actionBarFallback());
                assertInstanceOf(TranslatableContents.class, decoded.text().getContents());
                assertEquals(expected.text(), decoded.text());
            }
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }

    @Test
    void whisperDurationStaysReadableAndBounded() {
        assertEquals(80, CompanionDialogue.whisperDurationTicks(null));
        assertEquals(80, CompanionDialogue.whisperDurationTicks(Component.literal("短")));
        int prose = CompanionDialogue.whisperDurationTicks(Component.literal("字".repeat(50)));
        assertTrue(prose > 120 && prose < 200, "Long prose should linger longer but stay bounded");
        assertEquals(200, CompanionDialogue.whisperDurationTicks(Component.literal("字".repeat(400))));
    }

    @Test
    void taskRegistryCyclesDeterministically() {
        assertEquals(CompanionTasks.IDLE_ID, CompanionTasks.byId(null).id());
        assertEquals(CompanionTasks.GUARD_ID, CompanionTasks.next(CompanionTasks.IDLE_ID).id());
        assertEquals(CompanionTasks.GUIDE_ID, CompanionTasks.next(CompanionTasks.GUARD_ID).id());
        assertEquals(CompanionTasks.STAY_ID, CompanionTasks.next(CompanionTasks.GUIDE_ID).id());
        assertTrue(CompanionTasks.STAY.seated());
        assertFalse(CompanionTasks.STAY.followsOwner());
    }

    @Test
    void offenseToDefenseWatchMathAndNonDismissibleSedationStateMachine() {
        // Offense marks: opening strike >80%, execute <35%, combo bonus cap, rift pursuit
        assertEquals(11.5F, SevenCursesWatch.applyOpeningStrike(10.0F, 90.0F, 100.0F), 1e-4F);
        assertEquals(10.0F, SevenCursesWatch.applyOpeningStrike(10.0F, 70.0F, 100.0F), 1e-4F);
        assertEquals(11.2F, SevenCursesWatch.applyExecuteBonus(10.0F, 30.0F, 100.0F), 1e-4F);
        assertEquals(1.0F, SevenCursesWatch.computeComboBonus(10.0F), 1e-4F);
        assertEquals(3.5F, SevenCursesWatch.computeComboBonus(100.0F), 1e-4F);
        assertEquals(11.0F, SevenCursesWatch.applyRiftPursuit(10.0F, true, false), 1e-4F);
        assertEquals(11.2F, SevenCursesWatch.applyRiftPursuit(10.0F, true, true), 1e-4F);

        // Reversed watch marks (1-HP pool, Fall +90%, Potion x2) and meltdown suspension
        int nagaBit = SevenCursesWatch.Stage.NAGA.bit();
        int lichBit = SevenCursesWatch.Stage.LICH.bit();
        for (int sen : new int[] {0, 25}) assertEquals(0.10F, SevenCursesWatch.senDamageMultiplier(sen));
        for (int sen : new int[] {26, 50}) assertEquals(0.40F, SevenCursesWatch.senDamageMultiplier(sen));
        for (int sen : new int[] {51, 75}) assertEquals(0.70F, SevenCursesWatch.senDamageMultiplier(sen));
        for (int sen : new int[] {76, 100}) assertEquals(0.90F, SevenCursesWatch.senDamageMultiplier(sen));

        assertEquals(1.0F, SevenCursesWatch.adjustIncomingWatchDamage(10.0F, nagaBit, false, 10, false), 1e-4F);
        assertEquals(19.0F, SevenCursesWatch.adjustIncomingWatchDamage(10.0F, lichBit, false, 10, true), 1e-4F);
        assertEquals(1.9F, SevenCursesWatch.adjustIncomingWatchDamage(10.0F, nagaBit | lichBit, false, 10, true), 1e-4F);
        assertEquals(10.0F, SevenCursesWatch.adjustIncomingWatchDamage(10.0F, nagaBit | lichBit, true, 10, true), 1e-4F);

        SevenCursesWatch.PoolDamage poolDamage = SevenCursesWatch.allocatePoolDamage(24.0F, 4.0F, 15.0F);
        assertEquals(4.0F, poolDamage.temporarySpent(), 1e-4F);
        assertEquals(15.0F, poolDamage.baseSpent(), 1e-4F);
        assertEquals(5.0F, poolDamage.redHealthDamage(), 1e-4F);
        assertEquals(new SevenCursesWatch.PoolDamage(2.0F, 0.0F, 0.0F),
                SevenCursesWatch.allocatePoolDamage(2.0F, 5.0F, 15.0F));
        assertEquals(new SevenCursesWatch.PoolDamage(0.0F, 3.0F, 0.0F),
                SevenCursesWatch.allocatePoolDamage(3.0F, 0.0F, 15.0F));
        assertEquals(new SevenCursesWatch.PoolDamage(0.0F, 0.0F, 0.0F),
                SevenCursesWatch.allocatePoolDamage(-1.0F, -2.0F, -3.0F));

        assertEquals(400, SevenCursesWatch.computeDoubledEffectDuration(200, false, false, false));
        assertEquals(-1, SevenCursesWatch.computeDoubledEffectDuration(-1, true, false, false));
        assertEquals(1, SevenCursesWatch.computeDoubledEffectDuration(1, false, true, false));
        assertEquals(200, SevenCursesWatch.computeDoubledEffectDuration(200, false, false, true));

        // Hallucinations escalate per reversed stage, persist at SEN=100, and are suppressed only by sedation
        assertEquals(0, HallucinationState.computeEffectiveTier(true, 0, false, false, true));
        assertEquals(2, HallucinationState.computeEffectiveTier(true, nagaBit | lichBit, false, false, true));
        assertEquals(6, HallucinationState.computeEffectiveTier(true, nagaBit, true, false, true));
        assertEquals(0, HallucinationState.computeEffectiveTier(true, 0x3F, false, true, true));
        assertTrue(HallucinationState.computeSeverity(2, 100, 1.0F) > 0.30F);
        assertTrue(HallucinationState.computeSeverity(2, 0, 1.0F) > HallucinationState.computeSeverity(2, 100, 1.0F));
        assertFalse(HallucinationState.shouldDesyncHostiles(4, false, 5));
        assertTrue(HallucinationState.shouldDesyncHostiles(5, false, 5));
        assertTrue(HallucinationState.shouldDesyncHostiles(2, true, 5));

        // Future Rabbit meltdown + syringe temporary sedation (shortens once by 40%, never disables pollution)
        CompanionRecord record = new CompanionRecord();
        record.triggerRewind(12000);
        assertTrue(record.rewinding());
        assertTrue(record.rewindSurvivedClean());
        assertFalse(record.sedated());

        assertTrue(record.applySedation(36000), "First syringe shortens meltdown by 40%");
        assertEquals(7200, record.rewindTicks());
        assertEquals(36000, record.sedationTicks());
        assertTrue(record.sedated());
        assertTrue(record.strongSedation());

        assertFalse(record.applySedation(36000), "Second syringe in same meltdown only refreshes sedation");
        assertEquals(7200, record.rewindTicks());

        // Late-game calibration = affection one-time hint eligibility
        CompanionRecord hintRec = new CompanionRecord();
        hintRec.setBond(80);
        assertFalse(CompanionSync.isEligibleForLateCalibrationHint(hintRec));
        hintRec.setProgressMask(0b001111); // 4 stages reversed
        assertTrue(CompanionSync.isEligibleForLateCalibrationHint(hintRec));
        hintRec.markCalibrationHintShown();
        assertFalse(CompanionSync.isEligibleForLateCalibrationHint(hintRec));
    }

    @Test
    void mushroomScaleTiersCoupleHealthAndCooldownsCleanly() {
        assertEquals(1.00F, PlayerScaleState.scaleForTier(0), 1e-4F);
        assertEquals(1.50F, PlayerScaleState.scaleForTier(1), 1e-4F);
        assertEquals(1.80F, PlayerScaleState.scaleForTier(2), 1e-4F);
        assertEquals(0.55F, PlayerScaleState.scaleForTier(-1), 1e-4F);
        assertEquals(0.40F, PlayerScaleState.scaleForTier(-2), 1e-4F);

        assertEquals(0.50D, PlayerScaleState.healthMultiplierForTier(1), 1e-4D);
        assertEquals(0.80D, PlayerScaleState.healthMultiplierForTier(2), 1e-4D);
        assertEquals(-0.45D, PlayerScaleState.healthMultiplierForTier(-1), 1e-4D);
        assertEquals(-0.60D, PlayerScaleState.healthMultiplierForTier(-2), 1e-4D);

        assertEquals(900, PlayerScaleState.cooldownForMaxTier(900, 1));
        assertEquals(1200, PlayerScaleState.cooldownForMaxTier(900, 2));
    }

    @Test
    void calibrationTiersAndArchiveFolioMaskProgressCleanly() {
        CompanionRecord record = new CompanionRecord();
        assertEquals(0, record.covenantLevel());
        assertEquals(0, record.archiveCount());

        assertEquals(1, record.addBond(15));
        assertEquals(1, record.covenantLevel());
        assertEquals(-1, record.addBond(10));
        assertEquals(2, record.addBond(20));
        assertEquals(2, record.covenantLevel());
        assertEquals(3, record.addBond(40));
        assertEquals(3, record.covenantLevel());
        assertEquals(CompanionRecord.MAX_BOND, record.addBond(999) == -1 ? record.bond() : -1);

        assertTrue(record.recordFolio(WonderlandArchiveBooks.Folio.RABBIT_HOLE));
        assertFalse(record.recordFolio(WonderlandArchiveBooks.Folio.RABBIT_HOLE));
        assertEquals(1, record.archiveCount());
        for (WonderlandArchiveBooks.Folio folio : WonderlandArchiveBooks.Folio.values()) {
            record.recordFolio(folio);
        }
        assertEquals(7, record.archiveCount());
        assertEquals(WonderlandArchiveBooks.ALL_FOLIOS_MASK, record.archiveMask());
    }

    @Test
    void lootAndLoreMappingsAndAllLocalizationsAreSymmetricAndNonEmpty() throws Exception {
        assertEquals(WonderlandArchiveBooks.Folio.SPIRE_PORTRAIT,
                WonderlandArchiveBooks.lootMapping(new ResourceLocation("twilightforest", "chests/tower_library"))
                        .orElseThrow().folio());
        assertEquals(WonderlandArchiveBooks.Folio.GOING_TO_ALICE,
                WonderlandArchiveBooks.lootMapping(new ResourceLocation("twilightforest", "chests/troll_vault_with_lamp"))
                        .orElseThrow().folio());
        assertTrue(WonderlandItemLore.lookup(new ResourceLocation("twilightforest", "lich_trophy")).isPresent());
        assertTrue(WonderlandItemLore.lookup(new ResourceLocation("twilightforest", "castle_brick")).isPresent());
        assertEquals(WonderlandBiomeWhispers.Chapter.WHITE_CASTLE,
                WonderlandBiomeWhispers.chapterForBiome(new ResourceLocation("twilightforest", "final_plateau"))
                        .orElseThrow());

        JsonObject zh = readJson("/assets/twilight_wonderland/lang/zh_cn.json");
        JsonObject en = readJson("/assets/twilight_wonderland/lang/en_us.json");
        assertEquals(zh.keySet(), en.keySet(), "zh_cn.json and en_us.json must have identical keys");
        assertNonBlankValues(zh, "zh_cn.json");
        assertNonBlankValues(en, "en_us.json");

        for (WonderlandArchiveBooks.Folio folio : WonderlandArchiveBooks.Folio.values()) {
            assertTrue(zh.has(folio.titleKey()), "Missing title: " + folio.titleKey());
            assertTrue(zh.has(folio.subtitleKey()), "Missing subtitle: " + folio.subtitleKey());
            assertTrue(zh.has(folio.companionCommentKey()), "Missing comment: " + folio.companionCommentKey());
            for (int p = 1; p <= folio.pageCount(); p++) {
                assertTrue(zh.has(folio.pageKey(p)), "Missing page: " + folio.pageKey(p));
            }
        }
        for (WonderlandBiomeWhispers.Chapter ch : WonderlandBiomeWhispers.Chapter.values()) {
            assertTrue(zh.has(ch.highKey()), "Missing high whisper: " + ch.highKey());
            assertTrue(zh.has(ch.lowKey()), "Missing low whisper: " + ch.lowKey());
            assertTrue(zh.has("dialogue.twilight_wonderland.companion.ask_biome." + ch.id()));
            if (ch.companionReacts()) {
                assertTrue(zh.has(ch.companionAsideKey()), "Missing companion aside: " + ch.companionAsideKey());
            }
        }
        for (String group : WonderlandItemLore.allGroups()) {
            assertTrue(zh.has("tooltip.twilight_wonderland.tf_lore." + group), "Missing lore: " + group);
            assertTrue(zh.has("tooltip.twilight_wonderland.tf_lore." + group + ".low"), "Missing low lore: " + group);
        }
        for (SevenCursesWatch.Stage stage : SevenCursesWatch.Stage.values()) {
            assertTrue(zh.has(stage.offenseTooltipKey()), "Missing offense key: " + stage.offenseTooltipKey());
            assertTrue(zh.has(stage.defenseTooltipKey()), "Missing defense key: " + stage.defenseTooltipKey());
            assertTrue(zh.has("dialogue.twilight_wonderland.companion.reversal." + stage.key()));
        }
        for (int tier = 0; tier <= 3; tier++) {
            assertTrue(zh.has(CompanionSync.calibrationTitleKey(tier)));
            assertTrue(zh.has("dialogue.twilight_wonderland.companion.greet_high.lv" + tier));
            assertTrue(zh.has("dialogue.twilight_wonderland.companion.greet_low.lv" + tier));
            assertTrue(zh.has("dialogue.twilight_wonderland.companion.feed.lv" + tier));
        }
        for (int i = 0; i < 6; i++) {
            assertTrue(zh.has("dialogue.twilight_wonderland.future_pollution." + i));
        }
        for (CompanionTargetStrategy s : CompanionTargetStrategy.values()) {
            assertTrue(zh.has(s.translationKey()), "Missing strategy key: " + s.translationKey());
            assertTrue(zh.has(s.descriptionKey()), "Missing strategy desc: " + s.descriptionKey());
        }
        for (CompanionCombatStyle c : CompanionCombatStyle.values()) {
            assertTrue(zh.has(c.translationKey()), "Missing combat style key: " + c.translationKey());
            assertTrue(zh.has(c.descriptionKey()), "Missing combat style desc: " + c.descriptionKey());
        }
    }

    private static JsonObject readJson(String resourcePath) throws Exception {
        try (var reader = new InputStreamReader(
                Objects.requireNonNull(CompanionSystemTest.class.getResourceAsStream(resourcePath),
                        "Missing resource: " + resourcePath),
                StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static void assertNonBlankValues(JsonObject obj, String label) {
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            assertFalse(entry.getValue().getAsString().isBlank(),
                    label + " has blank value for key: " + entry.getKey());
        }
    }
}
