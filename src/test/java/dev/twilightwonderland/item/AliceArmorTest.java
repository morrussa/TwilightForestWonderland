package dev.twilightwonderland.item;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.narrative.WonderlandItemLore;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AliceArmorTest {
    @Test
    void aliceArmorAssetsBonesAndElevatedBowGeometryAreValid() throws Exception {
        for (String path : List.of(
                "/assets/twilight_wonderland/geo/alice_armor.geo.json",
                "/assets/twilight_wonderland/animations/alice_armor.animation.json",
                "/assets/twilight_wonderland/textures/armor/alice_armor.png",
                "/assets/twilight_wonderland/models/item/alice_ribbon.json",
                "/assets/twilight_wonderland/models/item/alice_dress.json",
                "/assets/twilight_wonderland/models/item/alice_skirt.json",
                "/assets/twilight_wonderland/models/item/alice_shoes.json",
                "/assets/twilight_wonderland/textures/item/alice_ribbon.png",
                "/assets/twilight_wonderland/textures/item/alice_dress.png",
                "/assets/twilight_wonderland/textures/item/alice_skirt.png",
                "/assets/twilight_wonderland/textures/item/alice_shoes.png")) {
            assertNotNull(AliceArmorTest.class.getResource(path), "Missing packaged Alice armor asset: " + path);
        }

        JsonObject geo = readJson("/assets/twilight_wonderland/geo/alice_armor.geo.json");
        JsonArray bones = geo.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
        Set<String> boneNames = new HashSet<>();
        for (JsonElement elem : bones) {
            JsonObject bone = elem.getAsJsonObject();
            String name = bone.get("name").getAsString();
            boneNames.add(name);
            // Verify bow loop & tail cubes stay elevated above the vanilla head/hat layer (Y >= 32.5)
            if (name.startsWith("bow_")) {
                for (JsonElement cubeElem : bone.getAsJsonArray("cubes")) {
                    double minY = cubeElem.getAsJsonObject().getAsJsonArray("origin").get(1).getAsDouble();
                    assertTrue(minY >= 32.5, "Head bow cube " + name + " dips into player head/hat layer: Y=" + minY);
                }
            }
        }
        for (String required : List.of(
                "armorHead", "armorBody", "armorRightArm", "armorLeftArm",
                "armorRightLeg", "armorLeftLeg", "armorRightBoot", "armorLeftBoot")) {
            assertTrue(boneNames.contains(required), "Missing required GeoArmorRenderer bone: " + required);
        }
    }

    @Test
    void barrierCapacityGrowsAlongTheNormalRewardPath() {
        ArmorSet alice = ArmorSet.ALICE;
        assertEquals(0.0F, AliceArmorEffects.capacity(new ArmorSet.Worn(null, null, null, null)));
        assertEquals(2.0F, AliceArmorEffects.capacity(new ArmorSet.Worn(alice, null, null, null)));
        assertEquals(3.0F, AliceArmorEffects.capacity(new ArmorSet.Worn(alice, null, null, alice)));
        assertEquals(5.0F, AliceArmorEffects.capacity(new ArmorSet.Worn(alice, null, alice, alice)));
        assertEquals(8.0F, AliceArmorEffects.capacity(new ArmorSet.Worn(alice, alice, alice, alice)));
    }

    @Test
    void localizationAndLoreKeysExistInBothLanguages() throws Exception {
        JsonObject zh = readJson("/assets/twilight_wonderland/lang/zh_cn.json");
        JsonObject en = readJson("/assets/twilight_wonderland/lang/en_us.json");
        for (String piece : List.of("alice_ribbon", "alice_dress", "alice_skirt", "alice_shoes")) {
            assertTrue(WonderlandItemLore.lookup(new ResourceLocation("twilight_wonderland", piece)).isPresent(),
                    "Missing WonderlandItemLore registration for " + piece);
            String itemKey = "item.twilight_wonderland." + piece;
            String loreKey = "tooltip.twilight_wonderland.tf_lore." + piece;
            String lowKey = loreKey + ".low";
            for (String key : List.of(itemKey, loreKey, lowKey)) {
                assertTrue(zh.has(key), "zh_cn.json missing key: " + key);
                assertTrue(en.has(key), "en_us.json missing key: " + key);
            }
        }
        for (JsonObject language : List.of(zh, en)) {
            for (String part : List.of("ribbon", "shoes", "skirt", "dress")) {
                String key = "tooltip.twilight_wonderland.alice_armor." + part;
                assertTrue(language.has(key + ".effect"), key);
                assertTrue(language.has(key + ".source"), key);
            }
            for (ArmorSet set : ArmorSet.values()) {
                String key = set.translationKey();
                assertTrue(language.has(key), key);
                assertTrue(language.has(key + ".2"), key);
                assertEquals(set.pieces().size() == 4, language.has(key + ".4"), key);
            }
        }
        assertEquals("梦游仙境的少女", zh.get(ArmorSet.ALICE.translationKey()).getAsString());
    }

    private static JsonObject readJson(String resourcePath) throws Exception {
        try (var reader = new InputStreamReader(
                Objects.requireNonNull(AliceArmorTest.class.getResourceAsStream(resourcePath),
                        "Missing resource: " + resourcePath),
                StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
