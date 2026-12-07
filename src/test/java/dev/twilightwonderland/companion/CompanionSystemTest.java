package dev.twilightwonderland.companion;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.hallucination.HallucinationState;
import dev.twilightwonderland.messenger.MessengerResources;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import dev.twilightwonderland.narrative.WonderlandBiomeWhispers;
import dev.twilightwonderland.narrative.WonderlandItemLore;
import dev.twilightwonderland.scale.PlayerScaleState;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class CompanionSystemTest {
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

        try (var reader = new InputStreamReader(Objects.requireNonNull(
                CompanionSystemTest.class.getResourceAsStream(
                        "/assets/twilight_wonderland/animations/rabbit_messenger_maiden.animation.json")),
                StandardCharsets.UTF_8)) {
            JsonObject animRoot = JsonParser.parseReader(reader).getAsJsonObject();
            JsonObject anims = animRoot.getAsJsonObject("animations");
            for (String clip : List.of("idle", "walk", "run", "sit", "talk", "attack", "hurt", "vanish", "blink")) {
                assertTrue(anims.has("animation.rabbit_messenger." + clip), "Missing clip: " + clip);
            }
        }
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

        // Reversed watch marks (1-HP + SEN DR, Fall +90%, Potion x2) and meltdown suspension
        int nagaBit = SevenCursesWatch.Stage.NAGA.bit();
        int lichBit = SevenCursesWatch.Stage.LICH.bit();
        assertEquals(0.90F, SevenCursesWatch.senDamageMultiplier(100), 1e-4F);
        assertEquals(0.70F, SevenCursesWatch.senDamageMultiplier(70), 1e-4F);
        assertEquals(0.40F, SevenCursesWatch.senDamageMultiplier(40), 1e-4F);
        assertEquals(0.10F, SevenCursesWatch.senDamageMultiplier(15), 1e-4F);

        assertEquals(1.0F, SevenCursesWatch.adjustIncomingWatchDamage(10.0F, nagaBit, false, 10, false), 1e-4F);
        assertEquals(19.0F, SevenCursesWatch.adjustIncomingWatchDamage(10.0F, lichBit, false, 10, true), 1e-4F);
        assertEquals(1.9F, SevenCursesWatch.adjustIncomingWatchDamage(10.0F, nagaBit | lichBit, false, 10, true), 1e-4F);
        assertEquals(10.0F, SevenCursesWatch.adjustIncomingWatchDamage(10.0F, nagaBit | lichBit, true, 10, true), 1e-4F);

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

        JsonObject tfZh = readJson("/assets/twilightforest/lang/zh_cn.json");
        JsonObject tfEn = readJson("/assets/twilightforest/lang/en_us.json");
        assertEquals(tfZh.keySet(), tfEn.keySet(), "Overridden twilightforest lang files must have identical keys");
        assertNonBlankValues(tfZh, "twilightforest zh_cn.json");
        assertNonBlankValues(tfEn, "twilightforest en_us.json");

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
