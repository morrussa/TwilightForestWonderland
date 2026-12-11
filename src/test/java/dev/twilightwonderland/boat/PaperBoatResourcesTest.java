package dev.twilightwonderland.boat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.client.boat.PaperBoatModel;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class PaperBoatResourcesTest {
    private static final String ASSETS = "/assets/twilight_wonderland/";

    @Test
    void itemModelUsesCustomOrigamiRendererAndSeparateGuiIconInsteadOfObjMesh() throws IOException {
        assertNull(resourceOrNull(ASSETS + "models/item/paper_boat.obj"), "Legacy OBJ mesh must be removed");
        assertNull(resourceOrNull(ASSETS + "models/item/paper_boat.mtl"), "Legacy MTL material must be removed");

        JsonObject model = json(ASSETS + "models/item/paper_boat.json");
        assertEquals("forge:separate_transforms", model.get("loader").getAsString());

        JsonObject base = model.getAsJsonObject("base");
        assertNotNull(base, "Missing base 3D renderer model");
        assertEquals("minecraft:builtin/entity", base.get("parent").getAsString());

        JsonObject gui = model.getAsJsonObject("perspectives").getAsJsonObject("gui");
        assertEquals("forge:item_layers", gui.get("loader").getAsString());
        assertEquals("twilight_wonderland:item/paper_boat_icon",
                gui.getAsJsonObject("textures").get("layer0").getAsString());
        assertEquals("twilight_wonderland:item/paper_boat_icon_accent",
                gui.getAsJsonObject("textures").get("layer1").getAsString());
    }

    @Test
    void entityAndIconTexturesHaveExpectedPixelArtDimensions() throws IOException {
        assertImageSize(ASSETS + "textures/entity/paper_boat.png", 64, 64);
        assertImageSize(ASSETS + "textures/item/paper_boat.png", 64, 64);
        assertImageSize(ASSETS + "textures/item/paper_boat_icon.png", 16, 16);
        assertImageSize(ASSETS + "textures/item/paper_boat_icon_accent.png", 16, 16);
    }

    @Test
    void watertightOrigamiModelBuildsClosedHullAndTaperedWaterMask() {
        PaperBoatModel model = new PaperBoatModel();
        assertTrue(model.staticQuadCount() >= 60, "Hull + cuff + end-caps must be populated");
        assertEquals(4, model.waterMaskQuadCount(), "Tapered water mask must cover all 4 longitudinal hull bands");
    }

    @Test
    void pastelTintPreservesUndyedWhiteAndSoftensDyeColors() {
        assertEquals(PaperBoatColors.UNDYED, PaperBoatColors.sanitize(-99));
        assertEquals(PaperBoatColors.UNDYED, PaperBoatColors.sanitize(PaperBoatColors.WHITE_ID));
        assertEquals(6, PaperBoatColors.sanitize(6)); // pink

        float[] undyed = PaperBoatColors.tintRgb(PaperBoatColors.UNDYED);
        assertArrayEquals(new float[] {1.0F, 1.0F, 1.0F}, undyed, 1.0E-5F);

        float[] blue = PaperBoatColors.tintRgb(3); // light_blue
        assertTrue(blue[2] > blue[0], "Light blue dye should tilt tint toward blue");
        assertTrue(blue[0] > 0.45F, "Pastel blend must keep paper soft and readable");
        assertEquals(0xFFFFFF, PaperBoatColors.tintPackedRgb(PaperBoatColors.UNDYED));
    }

    private static void assertImageSize(String path, int width, int height) throws IOException {
        try (InputStream stream = resource(path)) {
            var image = ImageIO.read(stream);
            assertNotNull(image, path);
            assertEquals(width, image.getWidth(), path + " width");
            assertEquals(height, image.getHeight(), path + " height");
        }
    }

    private static JsonObject json(String path) throws IOException {
        try (var reader = new InputStreamReader(resource(path), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static InputStream resource(String path) {
        InputStream input = resourceOrNull(path);
        assertNotNull(input, path);
        return input;
    }

    private static InputStream resourceOrNull(String path) {
        return PaperBoatResourcesTest.class.getResourceAsStream(path);
    }
}
