package dev.twilightwonderland.client.item;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CartridgeResourcesTest {
    private static final String ASSETS = "/assets/twilight_wonderland/";
    private static final String DATA = "/data/twilight_wonderland/";
    private static final Map<String, String> EXTRAS = Map.of("standard", "minecraft:iron_nugget", "tracer", "twilightforest:torchberries",
            "scatter", "minecraft:sand", "blank", "");

    @Test
    void recipesUnlockSixOfTheMatchingCartridge() throws IOException {
        for (var entry : EXTRAS.entrySet()) {
            String name = entry.getKey() + "_cartridge";
            var recipe = json(DATA + "recipes/" + name + ".json");
            assertEquals("minecraft:crafting_shapeless", recipe.get("type").getAsString());
            var expected = new HashSet<>(Set.of("minecraft:copper_ingot", "minecraft:gunpowder"));
            if (!entry.getValue().isEmpty()) expected.add(entry.getValue());
            var items = recipe.getAsJsonArray("ingredients");
            assertEquals(expected.size(), items.size());
            for (var item : items) assertTrue(expected.remove(item.getAsJsonObject().get("item").getAsString()));
            assertEquals("twilight_wonderland:" + name, recipe.getAsJsonObject("result").get("item").getAsString());
            assertEquals(6, recipe.getAsJsonObject("result").get("count").getAsInt());
            var unlock = json(DATA + "advancements/recipes/" + name + ".json");
            assertEquals("twilight_wonderland:" + name, unlock.getAsJsonObject("rewards").getAsJsonArray("recipes").get(0).getAsString());
        }
    }

    @Test
    void iconsAreUprightAtInventorySizeWithAlignedBases() throws IOException {
        for (String type : EXTRAS.keySet()) {
            String name = type + "_cartridge";
            var model = json(ASSETS + "models/item/" + name + ".json");
            assertEquals("twilight_wonderland:item/" + name, model.getAsJsonObject("textures").get("layer0").getAsString());
            try (var stream = resource(ASSETS + "textures/item/" + name + ".png")) {
                var image = ImageIO.read(stream);
                assertEquals(16, image.getWidth());
                assertEquals(16, image.getHeight());
                int base = -1;
                for (int y = 0; y < 16; y++) {
                    int left = 16, right = -1;
                    for (int x = 0; x < 16; x++) if ((image.getRGB(x, y) >>> 24) != 0) {
                        left = Math.min(left, x);
                        right = x;
                    }
                    if (right >= 0) {
                        assertEquals(15, left + right, name + " row " + y);
                        base = y;
                    }
                }
                assertEquals(14, base);
            }
        }
    }

    private static JsonObject json(String path) throws IOException {
        try (var reader = new InputStreamReader(resource(path), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static InputStream resource(String path) {
        var input = CartridgeResourcesTest.class.getResourceAsStream(path);
        assertNotNull(input, path);
        return input;
    }
}
