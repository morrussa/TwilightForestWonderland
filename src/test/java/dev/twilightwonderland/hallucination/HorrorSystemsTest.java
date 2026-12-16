package dev.twilightwonderland.hallucination;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.client.audio.WonderlandAudioDirector;
import dev.twilightwonderland.narrative.WonderlandBiomeWhispers;
import dev.twilightwonderland.sen.WonderlandSenErosion;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class HorrorSystemsTest {
    @Test
    void bespokeRabbitAndHorrorAudioFilesAndSubtitlesArePackaged() throws Exception {
        List<String> expectedOggs = List.of(
                "rabbit/gasp_1.ogg", "rabbit/gasp_2.ogg", "rabbit/gasp_3.ogg",
                "rabbit/giggle_1.ogg", "rabbit/giggle_2.ogg", "rabbit/giggle_3.ogg",
                "rabbit/giggle_eerie_1.ogg", "rabbit/giggle_eerie_2.ogg",
                "rabbit/giggle_eerie_3.ogg", "rabbit/giggle_eerie_4.ogg",
                "rabbit/giggle_eerie_5.ogg", "rabbit/giggle_eerie_6.ogg",
                "rabbit/breath_1.ogg", "rabbit/breath_2.ogg", "rabbit/breath_3.ogg",
                "rabbit/breath_4.ogg", "rabbit/breath_5.ogg",
                "rabbit/hurt.ogg", "rabbit/hurt_2.ogg", "rabbit/hurt_3.ogg", "rabbit/hurt_4.ogg",
                "horror/flesh_squirm_1.ogg", "horror/flesh_squirm_2.ogg",
                "horror/flesh_rip.ogg", "horror/flesh_tug.ogg",
                "horror/wet_squelch_1.ogg", "horror/wet_squelch_2.ogg", "horror/wet_squelch_3.ogg",
                "horror/syringe_pierce.ogg",
                "horror/heartbeat_close.ogg", "horror/chest_clock_pulse.ogg",
                "horror/rear_breath.ogg",
                "horror/music_box_broken_1.ogg", "horror/music_box_broken_2.ogg",
                "horror/glass_knock.ogg", "horror/tinnitus_ring.ogg", "horror/void_hum.ogg"
        );
        for (String rel : expectedOggs) {
            assertNotNull(HorrorSystemsTest.class.getResource("/assets/twilight_wonderland/sounds/" + rel),
                    "Missing packaged audio file: " + rel);
        }

        JsonObject sounds = readJson("/assets/twilight_wonderland/sounds.json");
        JsonObject zh = readJson("/assets/twilight_wonderland/lang/zh_cn.json");
        JsonObject en = readJson("/assets/twilight_wonderland/lang/en_us.json");
        for (var entry : sounds.entrySet()) {
            JsonObject obj = entry.getValue().getAsJsonObject();
            String subtitle = obj.get("subtitle").getAsString();
            assertTrue(zh.has(subtitle), "Missing zh_cn subtitle: " + subtitle);
            assertTrue(en.has(subtitle), "Missing en_us subtitle: " + subtitle);
            for (JsonElement s : obj.getAsJsonArray("sounds")) {
                String loc = s.getAsString();
                assertTrue(loc.startsWith("twilight_wonderland:"), "Unexpected sound namespace: " + loc);
                String path = "/assets/twilight_wonderland/sounds/" + loc.substring("twilight_wonderland:".length()) + ".ogg";
                assertNotNull(HorrorSystemsTest.class.getResource(path), "sounds.json points to missing file: " + path);
            }
        }
    }

    @Test
    void lowSenBgmSilencingMatchesBlackSoulsRules() {
        // Low SEN in Wonderland silences BGM when unsedated and enabled
        assertTrue(WonderlandAudioDirector.shouldSilenceBgm(true, true, 30, 30, false, false, 0));
        assertTrue(WonderlandAudioDirector.shouldSilenceBgm(true, true, 0, 30, false, false, 0));
        assertFalse(WonderlandAudioDirector.shouldSilenceBgm(true, true, 31, 30, false, false, 0));
        // Sedation or disabling the toggle restores normal music
        assertFalse(WonderlandAudioDirector.shouldSilenceBgm(true, true, 10, 30, false, true, 0));
        assertFalse(WonderlandAudioDirector.shouldSilenceBgm(false, true, 0, 30, false, false, 0));
        // Meltdown silences BGM even outside Wonderland unless sedated
        assertTrue(WonderlandAudioDirector.shouldSilenceBgm(true, false, 80, 30, true, false, 0));
        assertFalse(WonderlandAudioDirector.shouldSilenceBgm(true, false, 80, 30, true, true, 0));
        // Active vacuum silence always suppresses BGM
        assertTrue(WonderlandAudioDirector.shouldSilenceBgm(false, false, 100, 30, false, true, 20));
    }

    @Test
    void naturalSenErosionAndEarlyTierZeroHorrorScaleCleanly() {
        // Outside Wonderland or while sedated, passive erosion pauses
        assertEquals(0, WonderlandSenErosion.computePassiveDrainIntervalTicks(false, false, true, true, false, 100));
        assertEquals(0, WonderlandSenErosion.computePassiveDrainIntervalTicks(true, true, true, true, false, 100));
        assertEquals(0, WonderlandSenErosion.computePassiveDrainIntervalTicks(true, false, true, true, false, 10));

        // Darker & ominous Wonderland areas erode faster than bright woodland
        int darkOminous = WonderlandSenErosion.computePassiveDrainIntervalTicks(true, false, true, true, false, 80);
        int brightWoods = WonderlandSenErosion.computePassiveDrainIntervalTicks(true, false, false, false, false, 80);
        assertTrue(darkOminous > 0 && brightWoods > darkOminous);

        assertEquals(6, WonderlandSenErosion.computeKillSenLoss(true, true, false));
        assertEquals(3, WonderlandSenErosion.computeKillSenLoss(false, true, false));
        assertEquals(1, WonderlandSenErosion.computeKillSenLoss(false, false, true));
        assertTrue(WonderlandSenErosion.isOminousChapter(WonderlandBiomeWhispers.Chapter.NAMELESS_WOODS));
        assertFalse(WonderlandSenErosion.isOminousChapter(WonderlandBiomeWhispers.Chapter.PAINTED_GARDEN));

        // Early Tier-0 low-SEN horror activates in Wonderland <= 60 and deepens <= 30, suppressed by sedation
        assertEquals(0.0F, HallucinationState.computeAmbientHorrorSeverity(85, 30, true, false, true, 1.0F), 1e-4F);
        float mild = HallucinationState.computeAmbientHorrorSeverity(50, 30, true, false, true, 1.0F);
        float deep = HallucinationState.computeAmbientHorrorSeverity(20, 30, true, false, true, 1.0F);
        assertTrue(mild >= 0.08F && mild < 0.30F, "Expected mild crack severity at SEN=50, got " + mild);
        assertTrue(deep >= 0.34F && deep <= 0.65F, "Expected deep dread severity at SEN=20, got " + deep);
        assertEquals(0.0F, HallucinationState.computeAmbientHorrorSeverity(10, 30, true, true, true, 1.0F), 1e-4F);
        assertEquals(0.0F, HallucinationState.computeAmbientHorrorSeverity(10, 30, false, false, true, 1.0F), 1e-4F);
    }

    private static JsonObject readJson(String path) throws Exception {
        try (var reader = new InputStreamReader(
                Objects.requireNonNull(HorrorSystemsTest.class.getResourceAsStream(path), "Missing: " + path),
                StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
