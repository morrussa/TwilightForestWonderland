package dev.twilightwonderland.item;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.client.item.MedicinePoses;
import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.scale.PlayerScaleState;
import dev.twilightwonderland.scale.WonderlandScale;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class MedicineAndScaleTest {
    @Test
    void medicineModelsTexturesRecipesAndDrawOrderAreValid() throws Exception {
        for (String path : List.of(
                "/assets/twilight_wonderland/models/item/sedative_syringe.json",
                "/assets/twilight_wonderland/models/item/sedative_tablets.json",
                "/assets/twilight_wonderland/models/item/medicine/syringe_body.json",
                "/assets/twilight_wonderland/models/item/medicine/syringe_plunger.json",
                "/assets/twilight_wonderland/models/item/medicine/syringe_fluid.json",
                "/assets/twilight_wonderland/models/item/medicine/tablet_bottle.json",
                "/assets/twilight_wonderland/models/item/medicine/tablet_cap.json",
                "/assets/twilight_wonderland/models/item/medicine/tablet.json",
                "/assets/twilight_wonderland/textures/item/sedative_syringe.png",
                "/assets/twilight_wonderland/textures/item/sedative_tablets.png",
                "/assets/twilight_wonderland/textures/hallucination/blood_drag.png",
                "/assets/twilight_wonderland/textures/hallucination/mirage_silhouette.png",
                "/assets/twilight_wonderland/textures/hallucination/reverse_footprint_left.png",
                "/assets/twilight_wonderland/textures/hallucination/reverse_footprint_right.png",
                "/assets/twilight_wonderland/textures/hallucination/vein_vignette.png",
                "/data/twilight_wonderland/recipes/sedative_syringe.json",
                "/data/twilight_wonderland/recipes/sedative_tablets.json")) {
            assertNotNull(MedicineAndScaleTest.class.getResource(path), "Missing packaged medicine asset: " + path);
        }

        // Translucent glass barrel must come AFTER inner red_liquid and rubber_stop so depth testing never hides fluid.
        JsonObject syringe = readJson("/assets/twilight_wonderland/models/item/sedative_syringe.json");
        JsonArray elements = syringe.getAsJsonArray("elements");
        assertTrue(elements.size() <= 12, "Syringe cuboid count must stay within budget");
        int fluidIndex = -1;
        int stopIndex = -1;
        int barrelIndex = -1;
        for (int i = 0; i < elements.size(); i++) {
            String name = elements.get(i).getAsJsonObject().get("name").getAsString();
            if ("red_liquid".equals(name)) fluidIndex = i;
            if ("rubber_stop".equals(name)) stopIndex = i;
            if ("clear_barrel".equals(name)) barrelIndex = i;
        }
        assertTrue(fluidIndex >= 0 && stopIndex >= 0 && barrelIndex >= 0, "Expected red_liquid, rubber_stop, clear_barrel");
        assertTrue(barrelIndex > fluidIndex && barrelIndex > stopIndex,
                "clear_barrel must render after red_liquid and rubber_stop");
    }

    @Test
    void medicinePosesAndSuppressionCurvesAreBoundedAndDeterministic() {
        MedicinePoses.Injection start = MedicinePoses.injection(0.0F);
        assertEquals(0.0F, start.raise(), 1e-4F);
        assertEquals(0.0F, start.jab(), 1e-4F);
        assertEquals(0.0F, start.push(), 1e-4F);
        assertEquals(0.0F, start.withdraw(), 1e-4F);

        MedicinePoses.Injection mid = MedicinePoses.injection(0.60F);
        assertEquals(1.0F, mid.raise(), 1e-4F);
        assertEquals(1.0F, mid.jab(), 1e-4F);
        assertTrue(mid.push() > 0.4F && mid.push() < 0.7F);
        assertEquals(0.0F, mid.withdraw(), 1e-4F);

        MedicinePoses.Injection end = MedicinePoses.injection(1.0F);
        assertEquals(1.0F, end.push(), 1e-4F);
        assertEquals(1.0F, end.withdraw(), 1e-4F);

        MedicinePoses.Tablets midTab = MedicinePoses.tablets(0.45F);
        assertEquals(1.0F, midTab.raise(), 1e-4F);
        assertEquals(1.0F, midTab.open(), 1e-4F);
        assertTrue(midTab.pour() > 0.7F);
        assertEquals(0.0F, midTab.swallow(), 1e-4F);

        assertEquals(0.0F, MedicinePoses.suppressionEnvelope(-1.0F), 1e-4F);
        assertTrue(MedicinePoses.suppressionEnvelope(2.0F) > 0.9F);
        assertEquals(0.0F, MedicinePoses.suppressionEnvelope(MedicinePoses.SUPPRESSION_TICKS), 1e-4F);

        assertTrue(MedicinePoses.suppressionImpact(1.5F) > 0.9F);
        assertEquals(0.0F, MedicinePoses.suppressionImpact(8.0F), 1e-4F);

        assertTrue(MedicinePoses.calmSting(1.0F) > 0.9F);
        assertEquals(0.0F, MedicinePoses.calmSting(MedicinePoses.CALM_STING_TICKS), 1e-4F);

        // Detailed choreography sub-curves stay bounded in [0, 1] with exact boundary behavior.
        assertEquals(0.0F, MedicinePoses.injectionAnticipation(0.0F), 1e-4F);
        assertTrue(MedicinePoses.injectionAnticipation(0.27F) > 0.95F);
        assertEquals(0.0F, MedicinePoses.injectionAnticipation(0.35F), 1e-4F);
        assertEquals(0.0F, MedicinePoses.injectionPullOut(0.79F), 1e-4F);
        assertEquals(1.0F, MedicinePoses.injectionPullOut(0.90F), 1e-4F);
        assertEquals(0.0F, MedicinePoses.injectionReturn(0.85F), 1e-4F);
        assertEquals(1.0F, MedicinePoses.injectionReturn(1.0F), 1e-4F);
        assertTrue(MedicinePoses.injectionArmFlinch(0.35F) > 0.95F);
        assertEquals(0.0F, MedicinePoses.injectionArmFlinch(0.50F), 1e-4F);

        assertEquals(0.0F, MedicinePoses.tabletCapTwist(0.10F), 1e-4F);
        assertEquals(1.0F, MedicinePoses.tabletCapTwist(0.25F), 1e-4F);
        assertTrue(MedicinePoses.tabletPourHold(0.45F) > 0.95F);
        assertEquals(0.0F, MedicinePoses.tabletPourHold(0.65F), 1e-4F);
        assertTrue(MedicinePoses.tabletPourShake(0.415F) > 0.9F);
        assertEquals(0.0F, MedicinePoses.tabletDrop(0.35F, 0), 1e-4F);
        assertEquals(1.0F, MedicinePoses.tabletDrop(0.50F, 0), 1e-4F);
        assertTrue(MedicinePoses.tabletDrop(0.49F, 1) > 0.4F && MedicinePoses.tabletDrop(0.49F, 1) < 0.6F);
        assertEquals(0.0F, MedicinePoses.tabletToss(0.64F), 1e-4F);
        assertEquals(1.0F, MedicinePoses.tabletToss(0.75F), 1e-4F);
        assertEquals(0.0F, MedicinePoses.tabletRecap(0.74F), 1e-4F);
        assertEquals(1.0F, MedicinePoses.tabletRecap(0.86F), 1e-4F);
        assertTrue(MedicinePoses.tabletSwallowTilt(0.72F) > 0.95F);
        assertEquals(0.0F, MedicinePoses.tabletSwallowTilt(0.90F), 1e-4F);
    }

    @Test
    void tabletsSedateWithoutShorteningIncidentTimer() {
        CompanionRecord record = new CompanionRecord();
        record.triggerRewind(10000);
        assertFalse(record.applySedation(1200, false), "Tablets must not shorten remaining incident duration");
        assertEquals(10000, record.rewindTicks());
        assertEquals(1200, record.sedationTicks());
        assertTrue(record.sedated());

        // Subsequent syringe can still shorten once by 40%.
        assertTrue(record.applySedation(2400, true));
        assertEquals(6000, record.rewindTicks());
        assertEquals(2400, record.sedationTicks());
    }

    @Test
    void pehkuiScaleReplacesLegacyPlayerScaleMixinSafely() throws Exception {
        assertEquals(1.0F, PlayerScaleState.getScale(null), 1e-4F);
        assertEquals(1.0F, WonderlandScale.get(null), 1e-4F);
        assertDoesNotThrow(() -> WonderlandScale.set(null, 1.5F));

        JsonObject mixins = readJson("/twilight_wonderland.mixins.json");
        JsonArray entries = mixins.getAsJsonArray("mixins");
        for (int i = 0; i < entries.size(); i++) {
            assertNotEquals("PlayerScaleMixin", entries.get(i).getAsString(),
                    "Legacy PlayerScaleMixin must not remain registered after Pehkui migration");
        }
    }

    @Test
    void medicineAndSimplifiedTooltipKeysExistInBothLanguages() throws Exception {
        JsonObject zh = readJson("/assets/twilight_wonderland/lang/zh_cn.json");
        JsonObject en = readJson("/assets/twilight_wonderland/lang/en_us.json");
        for (String key : List.of(
                "item.twilight_wonderland.sedative_syringe",
                "item.twilight_wonderland.sedative_tablets",
                "tooltip.twilight_wonderland.sedative_syringe.1",
                "tooltip.twilight_wonderland.sedative_syringe.2",
                "tooltip.twilight_wonderland.sedative_tablets.1",
                "tooltip.twilight_wonderland.sedative_tablets.2",
                "tooltip.twilight_wonderland.watch_shift",
                "message.twilight_wonderland.medicine_suppressed",
                "effect.twilight_wonderland.medicine_echo.0",
                "effect.twilight_wonderland.medicine_echo.1",
                "effect.twilight_wonderland.medicine_echo.2",
                "effect.twilight_wonderland.medicine_echo.3")) {
            assertTrue(zh.has(key), "zh_cn.json missing key: " + key);
            assertTrue(en.has(key), "en_us.json missing key: " + key);
        }
    }

    private static JsonObject readJson(String resourcePath) throws Exception {
        try (var reader = new InputStreamReader(
                Objects.requireNonNull(MedicineAndScaleTest.class.getResourceAsStream(resourcePath),
                        "Missing resource: " + resourcePath),
                StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
