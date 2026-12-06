package dev.twilightwonderland.companion;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.messenger.MessengerResources;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import dev.twilightwonderland.narrative.WonderlandBiomeWhispers;
import dev.twilightwonderland.narrative.WonderlandItemLore;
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
    void packagedModelsAnimationsAndFutureRabbitAssetsAreComplete() throws Exception {
        assertTrue(MessengerResources.packaged(), "Both maiden and beast geo/png/animation resources must be packaged");
        assertNotNull(CompanionSystemTest.class.getResource(
                "/assets/twilight_wonderland/textures/item/rabbit_charm_future.png"));
        assertNotNull(CompanionSystemTest.class.getResource(
                "/assets/twilight_wonderland/textures/item/rabbit_charm_future.png.mcmeta"));
        assertNotNull(CompanionSystemTest.class.getResource(
                "/assets/twilight_wonderland/models/item/rabbit_charm_future.json"));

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
    void sevenCursesDamageAndHealReversalMathAndFutureSealStateMachine() {
        // Unreversed curses: +25% incoming damage, -35% healing
        assertEquals(12.5F, SevenCursesWatch.adjustIncomingDamage(10.0F, 0), 1e-4F);
        assertEquals(6.5F, SevenCursesWatch.adjustHealing(10.0F, 0), 1e-4F);

        // Reversed blessings (Ur-Ghast & Glacier bits unlocked): -20% incoming damage, +50% healing
        int reversedMask = SevenCursesWatch.Stage.UR_GHAST.bit() | SevenCursesWatch.Stage.GLACIER.bit();
        assertEquals(8.0F, SevenCursesWatch.adjustIncomingDamage(10.0F, reversedMask), 1e-4F);
        assertEquals(15.0F, SevenCursesWatch.adjustHealing(10.0F, reversedMask), 1e-4F);

        // Future Rabbit 10-minute mutation & post-recovery seal dialogue state machine
        CompanionRecord record = new CompanionRecord();
        assertFalse(record.futureIncidentSeen());
        assertFalse(record.shouldOfferFutureDialogue());

        record.triggerRewind(12000);
        assertTrue(record.rewinding());
        assertEquals(12000, record.rewindTicks());
        assertTrue(record.futureIncidentSeen());
        assertTrue(record.shouldOfferFutureDialogue());

        record.setFutureLeakSealed(true);
        assertTrue(record.futureLeakSealed());
        assertFalse(record.shouldOfferFutureDialogue());
    }

    @Test
    void covenantBondTiersAndArchiveFolioMaskProgressCleanly() {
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

        // Idempotent folio recording across all 7 chapters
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
        // Verify Twilight Forest chest loot mappings & item lore lookups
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

        // Verify every Folio, Biome Chapter, Item Lore Group, Stage Reversal, and Covenant Tier key exists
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
            assertTrue(zh.has("dialogue.twilight_wonderland.companion.reversal." + stage.key()));
        }
        for (int tier = 0; tier <= 3; tier++) {
            assertTrue(zh.has(CompanionIntimacy.covenantTitleKey(tier)));
            assertTrue(zh.has("dialogue.twilight_wonderland.companion.greet_high.lv" + tier));
            assertTrue(zh.has("dialogue.twilight_wonderland.companion.greet_low.lv" + tier));
            assertTrue(zh.has("dialogue.twilight_wonderland.companion.feed.lv" + tier));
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
