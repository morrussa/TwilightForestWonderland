package dev.twilightwonderland.client.relic;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class RelicModelResourcesTest {
    private static final String ASSETS = "/assets/twilight_wonderland/";

    @Test
    void allAlteredRelicsHaveIndependentIcons() throws IOException {
        for (String name : List.of(
                "charm_of_life_1", "charm_of_life_2", "triple_bow", "glass_sword",
                "fortification_scepter", "lifedrain_scepter", "experiment_115",
                "phantom_helmet", "phantom_chestplate")) {
            JsonObject model = model(name);
            JsonObject rootTextures = model.has("textures") ? model.getAsJsonObject("textures") : null;
            JsonObject textures = rootTextures != null && rootTextures.has("layer0")
                    ? rootTextures
                    : model.getAsJsonObject("perspectives").getAsJsonObject("gui").getAsJsonObject("textures");
            String texture = textures.get("layer0").getAsString();
            assertTrue(texture.startsWith("twilight_wonderland:item/altered_" + name));
            assertImage("textures/" + texture.substring(texture.indexOf(':') + 1) + ".png");
        }
    }

    @Test
    void tripleBowRetainsThreePullStates() throws IOException {
        JsonObject bow = model("triple_bow");
        assertEquals(3, bow.getAsJsonArray("overrides").size());
        for (int i = 0; i < 3; i++) {
            assertResource("models/item/altered_triple_bow_pulling_" + i + ".json");
            assertImage("textures/item/altered_triple_bow_pulling_" + i + ".png");
        }
    }

    @Test
    void handModelsStayWithinTheCandidateBudget() throws IOException {
        assertEquals(23, model("glass_sword_handheld").getAsJsonArray("elements").size());
        assertEquals(22, model("fortification_scepter_handheld").getAsJsonArray("elements").size());
        assertEquals(22, model("lifedrain_scepter_handheld").getAsJsonArray("elements").size());
        assertImage("textures/item/altered_relic_inlay.png");
        assertImage("textures/armor/altered_phantom_1.png");
    }

    private static JsonObject model(String name) throws IOException {
        return json("models/item/altered_" + name + ".json");
    }

    private static JsonObject json(String path) throws IOException {
        try (InputStream stream = resource(path);
             InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static void assertImage(String path) throws IOException {
        try (InputStream stream = resource(path)) {
            assertNotNull(ImageIO.read(stream), path);
        }
    }

    private static void assertResource(String path) {
        assertNotNull(RelicModelResourcesTest.class.getResource(ASSETS + path), path);
    }

    private static InputStream resource(String path) {
        InputStream stream = RelicModelResourcesTest.class.getResourceAsStream(ASSETS + path);
        assertNotNull(stream, path);
        return stream;
    }
}
