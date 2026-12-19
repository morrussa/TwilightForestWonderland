package dev.twilightwonderland.dealer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.dealer.Roulette.Scene;
import org.junit.jupiter.api.Test;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.util.JsonUtil;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DealerResourcesTest {
    private static final String ROOT = "/assets/twilight_wonderland/";

    @Test void geckoLibCanBakeTheRigAndPlayEachSceneOnTime() throws IOException {
        var model = JsonUtil.GEO_GSON.fromJson(json("geo/dealer.geo.json"), Model.class);
        var tree = GeometryTree.fromModel(model);
        var rig = BakedModelFactory.DEFAULT_FACTORY.constructGeoModel(tree);
        var clips = json("animations/dealer.animation.json").getAsJsonObject("animations");
        var motion = JsonUtil.GEO_GSON.fromJson(clips, BakedAnimations.class);
        assertEquals(clips.keySet(), motion.animations().keySet());
        assertNotNull(motion.getAnimation("animation.dealer.idle"));
        var scenes = Map.of("appear", Scene.ARRIVE, "load", Scene.LOAD, "inward", Scene.HOUSE_SELF,
                "aim", Scene.HOUSE_OTHER, "offer", Scene.PLAYER_OTHER, "hit", Scene.PLAYER_OTHER,
                "laugh", Scene.LAUGH, "defeat", Scene.OFFER, "vanish", Scene.VANISH);
        scenes.forEach((name, scene) -> {
            var clip = motion.getAnimation("animation.dealer." + name);
            assertNotNull(clip, name);
            assertEquals(scene.ticks, clip.length(), 0.001, name);
        });
        for (var clip : motion.animations().values()) {
            assertTrue(clip.boneAnimations().length > 0, clip.name());
            for (var track : clip.boneAnimations())
                assertTrue(rig.getBone(track.boneName()).isPresent(), track.boneName());
        }
        for (String name : new String[]{"dealer", "dealer_ward"}) {
            try (var stream = getClass().getResourceAsStream(ROOT + "textures/entity/" + name + ".png")) {
                assertNotNull(stream, name);
                var skin = ImageIO.read(stream);
                assertEquals(tree.properties().textureWidth(), skin.getWidth());
                assertEquals(tree.properties().textureHeight(), skin.getHeight());
            }
        }
    }

    private static JsonObject json(String path) throws IOException {
        try (var stream = DealerResourcesTest.class.getResourceAsStream(ROOT + path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
