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
    void yellowHeartCapRegenAndCoexistenceMathIsDeterministic() {
        assertEquals(0.0F, AliceArmorEffects.computeYellowHpCap(false, false, false, false), 1e-4F);
        assertEquals(2.0F, AliceArmorEffects.computeYellowHpCap(true, false, false, false), 1e-4F);
        assertEquals(6.0F, AliceArmorEffects.computeYellowHpCap(true, false, false, true), 1e-4F);
        assertEquals(10.0F, AliceArmorEffects.computeYellowHpCap(true, false, true, true), 1e-4F);
        assertEquals(20.0F, AliceArmorEffects.computeYellowHpCap(true, true, true, true), 1e-4F);

        assertEquals(120, AliceArmorEffects.computeRegenDelayTicks(false));
        assertEquals(80, AliceArmorEffects.computeRegenDelayTicks(true));
        assertEquals(1.0F, AliceArmorEffects.computeRegenStep(1), 1e-4F);
        assertEquals(2.0F, AliceArmorEffects.computeRegenStep(2), 1e-4F);
        assertEquals(2.0F, AliceArmorEffects.computeRegenStep(4), 1e-4F);

        // Boots reduce fall damage by 35% when shielded; 2pc reduces full-barrier opening hit by 15%
        float fallWithBootsOnly = AliceArmorEffects.adjustIncomingHurtDamage(
                10.0F, true, true, 1, 4.0F, 4.0F, 4.0F);
        assertEquals(6.5F, fallWithBootsOnly, 1e-4F);

        float fallWithFullTwoPiece = AliceArmorEffects.adjustIncomingHurtDamage(
                10.0F, true, true, 2, 6.0F, 6.0F, 6.0F);
        assertEquals(5.525F, fallWithFullTwoPiece, 1e-4F);

        // Chestplate overflow damage gate clamps a lethal hit strictly to current absorption
        assertEquals(6.0F, AliceArmorEffects.applyOverflowDamageGate(24.0F, 6.0F, true, true), 1e-4F);
        assertEquals(24.0F, AliceArmorEffects.applyOverflowDamageGate(24.0F, 6.0F, true, false), 1e-4F);
        assertEquals(24.0F, AliceArmorEffects.applyOverflowDamageGate(24.0F, 0.5F, true, true), 1e-4F);
        assertEquals(4.0F, AliceArmorEffects.applyOverflowDamageGate(4.0F, 6.0F, true, true), 1e-4F);

        // Outer Alice barrier coexists cleanly outside Watch's 1-HP inner temporary health pool
        assertEquals(10.0F, AliceArmorEffects.syncOuterAlicePool(10.0F, 29.0F, 19.0F), 1e-4F);
        assertEquals(4.0F, AliceArmorEffects.syncOuterAlicePool(10.0F, 23.0F, 19.0F), 1e-4F);
        assertEquals(0.0F, AliceArmorEffects.syncOuterAlicePool(10.0F, 14.0F, 19.0F), 1e-4F);
        // External Golden Apple (+4) must not be claimed as Alice pool
        assertEquals(10.0F, AliceArmorEffects.syncOuterAlicePool(10.0F, 33.0F, 19.0F), 1e-4F);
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
        for (String key : List.of(
                "tooltip.twilight_wonderland.alice_armor.ribbon.effect",
                "tooltip.twilight_wonderland.alice_armor.ribbon.trait",
                "tooltip.twilight_wonderland.alice_armor.shoes.effect",
                "tooltip.twilight_wonderland.alice_armor.shoes.trait",
                "tooltip.twilight_wonderland.alice_armor.skirt.effect",
                "tooltip.twilight_wonderland.alice_armor.skirt.trait",
                "tooltip.twilight_wonderland.alice_armor.dress.effect",
                "tooltip.twilight_wonderland.alice_armor.dress.trait",
                "tooltip.twilight_wonderland.alice_armor.set_2",
                "tooltip.twilight_wonderland.alice_armor.set_4",
                "message.twilight_wonderland.alice_ribbon_found",
                "message.twilight_wonderland.alice_overflow_blocked")) {
            assertTrue(zh.has(key), "zh_cn.json missing key: " + key);
            assertTrue(en.has(key), "en_us.json missing key: " + key);
        }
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
