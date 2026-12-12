package dev.twilightwonderland.client.forest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

final class ForestAtmospherePaletteTest {
    private static final Path RESOURCES = Path.of("src/main/resources");

    @Test
    void senFactorTransitionsSmoothlyAroundThreshold() {
        assertEquals(0.0F, ForestAtmospherePalette.senFactor(0, 30), 1e-5F);
        assertEquals(0.0F, ForestAtmospherePalette.senFactor(22, 30), 1e-5F);
        float mid = ForestAtmospherePalette.senFactor(38, 30);
        assertEquals(0.5F, mid, 0.01F);
        assertEquals(1.0F, ForestAtmospherePalette.senFactor(54, 30), 1e-5F);
        assertEquals(1.0F, ForestAtmospherePalette.senFactor(100, 30), 1e-5F);
        assertTrue(ForestAtmospherePalette.senFactor(30, 30) < mid);
        assertTrue(ForestAtmospherePalette.senFactor(46, 30) > mid);
    }

    @Test
    void biomeThemesCoverCoreWonderlandChapters() {
        assertEquals(ForestAtmospherePalette.Theme.MAGIC_WOODS,
                ForestAtmospherePalette.themeForBiome(new ResourceLocation("twilightforest", "forest")));
        assertEquals(ForestAtmospherePalette.Theme.PAINTED_GARDEN,
                ForestAtmospherePalette.themeForBiome(new ResourceLocation("twilightforest", "enchanted_forest")));
        assertEquals(ForestAtmospherePalette.Theme.SPORE_WOODS,
                ForestAtmospherePalette.themeForBiome(new ResourceLocation("twilightforest", "mushroom_forest")));
        assertEquals(ForestAtmospherePalette.Theme.TEA_WOODS,
                ForestAtmospherePalette.themeForBiome(new ResourceLocation("twilightforest", "spooky_forest")));
        assertEquals(ForestAtmospherePalette.Theme.NAMELESS_WOODS,
                ForestAtmospherePalette.themeForBiome(new ResourceLocation("twilightforest", "dark_forest")));
        assertEquals(ForestAtmospherePalette.Theme.LAKE_OF_TEARS,
                ForestAtmospherePalette.themeForBiome(new ResourceLocation(TwilightWonderland.MOD_ID, "lake_of_tears")));
        assertEquals(ForestAtmospherePalette.Theme.WHITE_CASTLE,
                ForestAtmospherePalette.themeForBiome(new ResourceLocation("twilightforest", "final_plateau")));
    }

    @Test
    void highSenMagicWoodsFogIsIndigoVioletAndLowSenTightensSightline() {
        var profile = ForestAtmospherePalette.Theme.MAGIC_WOODS.profile();
        var high = profile.fogColor(1.0F);
        var low = profile.fogColor(0.0F);
        assertTrue(high.b() > high.r() && high.b() > high.g(), "High-SEN magic woods fog should lean indigo-violet");
        assertTrue(high.b() > low.b(), "Low-SEN fog should desaturate and darken compared to High-SEN fairytale haze");
        assertTrue(profile.farPlane(128.0F, 0.0F) < profile.farPlane(128.0F, 1.0F),
                "Low-SEN fog should pull far plane closer than High-SEN");
        assertTrue(profile.nearPlane(128.0F, 1.0F) < profile.farPlane(128.0F, 1.0F));
    }

    @Test
    void foliageTintEnchantsWoodlandsWithoutTouchingSpecialBiomes() {
        int vanillaOak = 0x59AE30;
        ResourceLocation forest = new ResourceLocation("twilightforest", "forest");
        ResourceLocation enchanted = new ResourceLocation("twilightforest", "enchanted_forest");
        ResourceLocation darkForest = new ResourceLocation("twilightforest", "dark_forest");
        ResourceLocation spooky = new ResourceLocation("twilightforest", "spooky_forest");

        int tintedForest = ForestAtmospherePalette.tintFoliage(vanillaOak, forest, 12, -34);
        assertNotEquals(vanillaOak, tintedForest, "Ordinary Wonderland forest foliage should receive enchanted tint");
        int blueOrig = vanillaOak & 0xFF;
        int blueTinted = tintedForest & 0xFF;
        assertTrue(blueTinted > blueOrig, "Enchanted emerald-teal foliage should lift blue channel over flat yellow-green");

        assertEquals(vanillaOak, ForestAtmospherePalette.tintFoliage(vanillaOak, enchanted, 12, -34));
        assertEquals(vanillaOak, ForestAtmospherePalette.tintFoliage(vanillaOak, darkForest, 12, -34));
        assertEquals(vanillaOak, ForestAtmospherePalette.tintFoliage(vanillaOak, spooky, 12, -34));
    }

    @Test
    void forestParticleDefinitionsPointToValidSprites() throws IOException {
        for (String name : new String[]{"forest_firefly", "forest_petal"}) {
            Path path = RESOURCES.resolve("assets/twilight_wonderland/particles/" + name + ".json");
            assertTrue(Files.isRegularFile(path), "Missing particle definition: " + path);
            JsonObject obj = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
            assertTrue(obj.has("textures") && obj.getAsJsonArray("textures").size() >= 1);
            String sprite = obj.getAsJsonArray("textures").get(0).getAsString();
            assertTrue(sprite.startsWith(TwilightWonderland.MOD_ID + ":"));
            String texName = sprite.substring((TwilightWonderland.MOD_ID + ":").length());
            assertTrue(Files.isRegularFile(
                            RESOURCES.resolve("assets/twilight_wonderland/textures/particle/" + texName + ".png")),
                    "Missing sprite texture for " + name + ": " + sprite);
        }
    }
}
