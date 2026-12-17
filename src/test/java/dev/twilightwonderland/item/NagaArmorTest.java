package dev.twilightwonderland.item;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.narrative.WonderlandItemLore;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class NagaArmorTest {
    private static final List<String> LOOT_ITEMS = List.of(
            "naga_steak", "cooked_naga_steak", "giant_bone", "serpent_tooth", "serpent_head_shell", "serpent_tail");
    private static final List<String> ARMOR_ITEMS = List.of("naga_helmet", "naga_boots");

    @Test
    void nagaArmorAssetsAndItemResourcesArePackaged() throws Exception {
        for (String path : List.of(
                "/assets/twilight_wonderland/geo/naga_armor.geo.json",
                "/assets/twilight_wonderland/animations/naga_armor.animation.json",
                "/assets/twilight_wonderland/textures/armor/naga_armor.png",
                "/data/twilight_wonderland/recipes/naga_helmet.json",
                "/data/twilight_wonderland/recipes/naga_boots.json",
                "/data/twilight_wonderland/advancements/recipes/naga_helmet.json",
                "/data/twilight_wonderland/advancements/recipes/naga_boots.json")) {
            assertNotNull(NagaArmorTest.class.getResource(path), "Missing packaged Naga asset: " + path);
        }
        for (String item : concat(LOOT_ITEMS, ARMOR_ITEMS)) {
            assertNotNull(NagaArmorTest.class.getResource("/assets/twilight_wonderland/models/item/" + item + ".json"),
                    "Missing item model: " + item);
            assertNotNull(NagaArmorTest.class.getResource("/assets/twilight_wonderland/textures/item/" + item + ".png"),
                    "Missing item texture: " + item);
        }

        JsonObject geo = readJson("/assets/twilight_wonderland/geo/naga_armor.geo.json");
        JsonObject geometry = geo.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        JsonObject description = geometry.getAsJsonObject("description");
        assertEquals("geometry.naga_armor", description.get("identifier").getAsString());
        assertEquals(64, description.get("texture_width").getAsInt());
        assertEquals(64, description.get("texture_height").getAsInt());

        Set<String> boneNames = new HashSet<>();
        boolean rightBootNegativeX = false;
        boolean leftBootPositiveX = false;
        for (JsonElement elem : geometry.getAsJsonArray("bones")) {
            JsonObject bone = elem.getAsJsonObject();
            String name = bone.get("name").getAsString();
            boneNames.add(name);
            if (name.equals("armorRightBoot") && bone.has("cubes")) {
                for (JsonElement cube : bone.getAsJsonArray("cubes")) {
                    assertTrue(cube.getAsJsonObject().getAsJsonArray("origin").get(0).getAsDouble() < 0,
                            "Right boot must sit on the negative-X side for GeoArmorRenderer");
                    rightBootNegativeX = true;
                }
            }
            if (name.equals("armorLeftBoot") && bone.has("cubes")) {
                for (JsonElement cube : bone.getAsJsonArray("cubes")) {
                    assertTrue(cube.getAsJsonObject().getAsJsonArray("origin").get(0).getAsDouble() >= 0,
                            "Left boot must sit on the positive-X side for GeoArmorRenderer");
                    leftBootPositiveX = true;
                }
            }
        }
        assertTrue(rightBootNegativeX && leftBootPositiveX, "Both boots must carry cubes");
        for (String required : List.of(
                "armorHead", "armorBody", "armorRightArm", "armorLeftArm",
                "armorRightLeg", "armorLeftLeg", "armorRightBoot", "armorLeftBoot")) {
            assertTrue(boneNames.contains(required), "Missing required GeoArmorRenderer bone: " + required);
        }

        assertImageSize("/assets/twilight_wonderland/textures/armor/naga_armor.png", 64, 64);
        for (String item : concat(LOOT_ITEMS, ARMOR_ITEMS)) {
            assertImageSize("/assets/twilight_wonderland/textures/item/" + item + ".png", 16, 16);
        }
    }

    @Test
    void nagaSetHasFourPiecesAndRecipesUseTheNewDrops() throws Exception {
        ArmorSet naga = ArmorSet.NAGA;
        assertEquals(4, naga.pieces().size());
        assertEquals(Set.of(
                new ResourceLocation("twilight_wonderland", "naga_helmet"),
                new ResourceLocation("twilightforest", "naga_chestplate"),
                new ResourceLocation("twilightforest", "naga_leggings"),
                new ResourceLocation("twilight_wonderland", "naga_boots")), new HashSet<>(naga.pieces()));

        JsonObject helmet = readJson("/data/twilight_wonderland/recipes/naga_helmet.json");
        assertEquals("minecraft:crafting_shaped", helmet.get("type").getAsString());
        assertEquals("twilight_wonderland:naga_helmet", helmet.getAsJsonObject("result").get("item").getAsString());
        assertTrue(pattern(helmet).contains("H"));
        assertTrue(helmet.getAsJsonObject("key").getAsJsonObject("H").get("item").getAsString()
                .equals("twilight_wonderland:serpent_head_shell"));
        assertEquals("twilight_wonderland:serpent_tooth",
                helmet.getAsJsonObject("key").getAsJsonObject("T").get("item").getAsString());
        assertEquals("twilightforest:naga_scale",
                helmet.getAsJsonObject("key").getAsJsonObject("S").get("item").getAsString());

        JsonObject boots = readJson("/data/twilight_wonderland/recipes/naga_boots.json");
        assertEquals("twilight_wonderland:naga_boots", boots.getAsJsonObject("result").get("item").getAsString());
        assertTrue(pattern(boots).contains("T"));
        assertEquals("twilight_wonderland:serpent_tail",
                boots.getAsJsonObject("key").getAsJsonObject("T").get("item").getAsString());
        assertEquals("twilight_wonderland:giant_bone",
                boots.getAsJsonObject("key").getAsJsonObject("G").get("item").getAsString());
        assertEquals("twilightforest:naga_scale",
                boots.getAsJsonObject("key").getAsJsonObject("S").get("item").getAsString());

        Map<String, String> cookingTypes = Map.of(
                "cooked_naga_steak_from_smelting", "minecraft:smelting",
                "cooked_naga_steak_from_smoking", "minecraft:smoking",
                "cooked_naga_steak_from_campfire", "minecraft:campfire_cooking");
        for (var entry : cookingTypes.entrySet()) {
            JsonObject recipe = readJson("/data/twilight_wonderland/recipes/" + entry.getKey() + ".json");
            assertEquals(entry.getValue(), recipe.get("type").getAsString());
            assertEquals("twilight_wonderland:naga_steak",
                    recipe.getAsJsonObject("ingredient").get("item").getAsString());
            assertEquals("twilight_wonderland:cooked_naga_steak",
                    recipe.getAsJsonObject("result").get("item").getAsString());
            assertTrue(recipe.get("cookingtime").getAsInt() > 0);
            assertTrue(recipe.get("experience").getAsFloat() > 0);
            assertNotNull(NagaArmorTest.class.getResource(
                            "/data/twilight_wonderland/advancements/recipes/" + entry.getKey() + ".json"),
                    "Missing recipe advancement: " + entry.getKey());
        }
    }

    @Test
    void localizationAndLoreKeysExistForNagaDropsAndArmor() throws Exception {
        JsonObject zh = readJson("/assets/twilight_wonderland/lang/zh_cn.json");
        JsonObject en = readJson("/assets/twilight_wonderland/lang/en_us.json");
        for (String item : concat(LOOT_ITEMS, ARMOR_ITEMS)) {
            assertTrue(WonderlandItemLore.lookup(new ResourceLocation("twilight_wonderland", item)).isPresent(),
                    "Missing WonderlandItemLore registration for " + item);
            String itemKey = "item.twilight_wonderland." + item;
            String loreKey = "tooltip.twilight_wonderland.tf_lore." + item;
            for (String key : List.of(itemKey, loreKey, loreKey + ".low")) {
                assertTrue(zh.has(key), "zh_cn.json missing key: " + key);
                assertTrue(en.has(key), "en_us.json missing key: " + key);
            }
        }
        for (JsonObject language : List.of(zh, en)) {
            String key = ArmorSet.NAGA.translationKey();
            assertTrue(language.has(key), key);
            assertTrue(language.has(key + ".2"), key);
            assertTrue(language.has(key + ".4"), key);
        }
    }

    private static List<String> concat(List<String> a, List<String> b) {
        return java.util.stream.Stream.concat(a.stream(), b.stream()).toList();
    }

    private static String pattern(JsonObject recipe) {
        StringBuilder sb = new StringBuilder();
        for (JsonElement row : recipe.getAsJsonArray("pattern")) sb.append(row.getAsString());
        return sb.toString();
    }

    private static void assertImageSize(String resourcePath, int width, int height) throws Exception {
        try (InputStream in = Objects.requireNonNull(NagaArmorTest.class.getResourceAsStream(resourcePath),
                "Missing image: " + resourcePath)) {
            BufferedImage image = ImageIO.read(in);
            assertNotNull(image, "Unreadable image: " + resourcePath);
            assertEquals(width, image.getWidth(), resourcePath + " width");
            assertEquals(height, image.getHeight(), resourcePath + " height");
        }
    }

    private static JsonObject readJson(String resourcePath) throws Exception {
        try (var reader = new InputStreamReader(
                Objects.requireNonNull(NagaArmorTest.class.getResourceAsStream(resourcePath),
                        "Missing resource: " + resourcePath),
                StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
