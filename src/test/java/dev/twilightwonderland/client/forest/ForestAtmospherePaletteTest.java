package dev.twilightwonderland.client.forest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandClientConfig;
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

        assertEquals(0, ForestAtmospherePalette.senTintBand(0.0F));
        assertEquals(3, ForestAtmospherePalette.senTintBand(1.0F));
        assertEquals(0.0F, ForestAtmospherePalette.bandToSenFactor(0), 1e-5F);
        assertEquals(1.0F, ForestAtmospherePalette.bandToSenFactor(3), 1e-5F);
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
    void foliageTintShiftsBetweenHighSenStorybookAndLowSenWardAsh() {
        int vanillaOak = 0x59AE30;
        ResourceLocation forest = new ResourceLocation("twilightforest", "forest");
        ResourceLocation enchanted = new ResourceLocation("twilightforest", "enchanted_forest");
        ResourceLocation darkForest = new ResourceLocation("twilightforest", "dark_forest");
        ResourceLocation spooky = new ResourceLocation("twilightforest", "spooky_forest");

        int highSenForest = ForestAtmospherePalette.tintFoliage(vanillaOak, forest, 12, -34, 1.0F);
        int lowSenForest = ForestAtmospherePalette.tintFoliage(vanillaOak, forest, 12, -34, 0.0F);
        assertNotEquals(vanillaOak, highSenForest, "Ordinary Wonderland forest foliage should receive storybook tint");
        assertNotEquals(highSenForest, lowSenForest, "Low-SEN foliage should visibly desaturate from High-SEN storybook tint");
        int blueOrig = vanillaOak & 0xFF;
        int blueHigh = highSenForest & 0xFF;
        assertTrue(blueHigh > blueOrig, "High-SEN storybook foliage should lift blue channel over flat yellow-green");
        int greenHigh = (highSenForest >> 8) & 0xFF;
        int greenLow = (lowSenForest >> 8) & 0xFF;
        assertTrue(greenLow < greenHigh, "Low-SEN ash foliage should drain green vibrancy compared to High-SEN");

        int highGrass = ForestAtmospherePalette.tintGrass(vanillaOak, forest, 12, -34, 1.0F);
        int lowGrass = ForestAtmospherePalette.tintGrass(vanillaOak, forest, 12, -34, 0.0F);
        assertNotEquals(highGrass, lowGrass, "Grass tint should peel between High SEN and Low SEN");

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

    @Test
    void celestialSkyTexturesExistForBothClockStyles() {
        for (String name : new String[]{
                "eclipse_moon_veil",
                "eclipse_dial_face",
                "eclipse_dial_fracture",
                "eclipse_hand_hour",
                "eclipse_hand_minute",
                "star_glint"
        }) {
            Path path = RESOURCES.resolve("assets/twilight_wonderland/textures/environment/" + name + ".png");
            assertTrue(Files.isRegularFile(path), "Missing sky environment texture: " + path);
        }
        assertEquals(WonderlandClientConfig.SkyClockStyle.STAR_CONSTELLATION,
                WonderlandClientConfig.magicForestSkyClockStyle(),
                "Star constellation sky clock should be the default style");
    }
}
