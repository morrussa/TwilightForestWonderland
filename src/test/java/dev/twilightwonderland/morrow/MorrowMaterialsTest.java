package dev.twilightwonderland.morrow;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Resource tests don't bootstrap Forge. Registry and placed-state checks live in MorrowGameTests. */
final class MorrowMaterialsTest {
    private static final String ASSETS = "/assets/twilight_wonderland/";
    private static final String DATA = "/data/twilight_wonderland/";

    @Test void allMasonryHasNamesToolsLootRecipesAndModels() throws IOException {
        var names = new HashSet<String>();
        var zh = json(ASSETS + "lang/zh_cn.json");
        var en = json(ASSETS + "lang/en_us.json");
        for (var id : json(DATA + "tags/blocks/morrow_masonry.json").getAsJsonArray("values")) {
            assertTrue(id.getAsString().startsWith("twilight_wonderland:morrow_"));
            String name = id.getAsString().split(":")[1];
            assertTrue(names.add(name));
            for (var lang : List.of(zh, en)) assertTrue(lang.has("block.twilight_wonderland." + name), name);
            assertEquals("minecraft:block", json(DATA + "loot_tables/blocks/" + name + ".json").get("type").getAsString());
            var result = json(DATA + "recipes/" + name + ".json").get("result");
            assertEquals(id, result.isJsonObject() ? result.getAsJsonObject().get("item") : result);
            assertEquals("twilight_wonderland:block/" + name,
                    json(ASSETS + "models/item/" + name + ".json").get("parent").getAsString());
            var states = json(ASSETS + "blockstates/" + name + ".json").getAsJsonObject("variants");
            if (name.endsWith("_stairs")) assertEquals(40, states.size());
            if (name.endsWith("_slab")) assertEquals(3, states.size());
            for (var key : states.keySet()) {
                var entry = states.get(key);
                if (entry.isJsonArray()) {
                    assertEquals(3, entry.getAsJsonArray().size());
                    for (var variant : entry.getAsJsonArray()) checkModel(variant.getAsJsonObject());
                } else checkModel(entry.getAsJsonObject());
            }
        }
        assertEquals(18, names.size());
        for (String tag : Set.of("mineable/pickaxe", "needs_iron_tool")) {
            assertTrue(json("/data/minecraft/tags/blocks/" + tag + ".json").getAsJsonArray("values")
                    .contains(new com.google.gson.JsonPrimitive("#twilight_wonderland:morrow_masonry")));
        }
    }

    private static void checkModel(JsonObject variant) throws IOException {
        var model = json(ASSETS + "models/" + variant.get("model").getAsString().split(":")[1] + ".json");
        for (var texture : model.getAsJsonObject("textures").entrySet()) {
            String path = ASSETS + "textures/" + texture.getValue().getAsString().split(":")[1] + ".png";
            try (var file = MorrowMaterialsTest.class.getResourceAsStream(path)) {
                assertNotNull(file, path);
                var image = ImageIO.read(file);
                assertEquals(16, image.getWidth());
                assertEquals(16, image.getHeight());
            }
        }
    }

    private static JsonObject json(String path) throws IOException {
        try (var input = MorrowMaterialsTest.class.getResourceAsStream(path)) {
            assertNotNull(input, path);
            return JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
