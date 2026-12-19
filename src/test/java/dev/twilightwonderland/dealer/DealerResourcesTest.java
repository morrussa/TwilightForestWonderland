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
import java.util.HashSet;
import java.util.List;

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
        var used = new HashSet<String>();
        for (var scene : Scene.values()) {
            for (boolean live : List.of(false, true)) {
                String name = "animation.dealer." + scene.clip(live);
                used.add(name);
                var clip = motion.getAnimation(name);
                assertNotNull(clip, name);
                if (scene.ticks > 0) assertEquals(scene.ticks, clip.length(), 0.001, name);
            }
        }
        assertEquals(used, clips.keySet());
        for (var clip : motion.animations().values()) {
            assertTrue(clip.boneAnimations().length > 0, clip.name());
            for (var track : clip.boneAnimations())
                assertTrue(rig.getBone(track.boneName()).isPresent(), track.boneName());
        }
        for (String secondary : new String[]{
                "hat", "hat_card", "bowtie",
                "left_middle", "left_ring", "left_pinky",
                "right_middle", "right_ring", "right_pinky",
                "right_claw_hand", "right_claw_thumb", "right_claw_index", "right_claw_middle", "right_claw_ring", "right_claw_pinky",
                "left_claw_hand", "left_claw_thumb", "left_claw_index", "left_claw_middle", "left_claw_ring", "left_claw_pinky",
                "tassel_left", "tassel_right", "deck", "chip_1", "chip_2", "chip_3"
        }) {
            assertTrue(rig.getBone(secondary).isPresent(), "Missing subdivided bone: " + secondary);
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

    @Test void keyframesAreNumericAndInsideTheirClips() throws IOException {
        var clips = json("animations/dealer.animation.json").getAsJsonObject("animations");
        clips.entrySet().forEach(entry -> {
            var clip = entry.getValue().getAsJsonObject();
            double length = clip.get("animation_length").getAsDouble();
            for (var bone : clip.getAsJsonObject("bones").entrySet()) {
                for (var channel : bone.getValue().getAsJsonObject().entrySet()) {
                    double last = -1;
                    for (var key : channel.getValue().getAsJsonObject().entrySet()) {
                        String label = entry.getKey() + "/" + bone.getKey() + "/" + key.getKey();
                        double t = Double.parseDouble(key.getKey());
                        assertTrue(t >= 0 && t > last && t <= length, label);
                        last = t;
                        var vector = key.getValue().getAsJsonObject().getAsJsonArray("vector");
                        assertEquals(3, vector.size(), label);
                        for (var axis : vector)
                            assertTrue(axis.getAsJsonPrimitive().isNumber() && Double.isFinite(axis.getAsDouble()), label);
                    }
                }
            }
        });
    }

    @Test void shotsOnlyDivergeAfterTheTriggerBreaks() throws IOException {
        var clips = json("animations/dealer.animation.json").getAsJsonObject("animations");
        for (var scene : List.of(Scene.HOUSE_SELF, Scene.HOUSE_OTHER, Scene.PLAYER_OTHER)) {
            var live = clips.getAsJsonObject("animation.dealer." + scene.clip(true)).getAsJsonObject("bones");
            var blank = clips.getAsJsonObject("animation.dealer." + scene.clip(false)).getAsJsonObject("bones");
            assertNotEquals(live, blank, scene.name());
            assertEquals(windup(live), windup(blank), scene.name());
            if (!scene.playerShot()) {
                var trigger = live.getAsJsonObject("left_index").getAsJsonObject("rotation");
                assertTrue(trigger.has(Double.toString(Roulette.FIRE_TICK / 20.0)));
                assertNotEquals(live.get("pistol"), blank.get("pistol"));
            }
        }
    }

    private static JsonObject windup(JsonObject bones) {
        var start = bones.deepCopy();
        for (var bone : start.entrySet())
            for (var channel : bone.getValue().getAsJsonObject().entrySet())
                channel.getValue().getAsJsonObject().keySet().removeIf(t -> Double.parseDouble(t) * 20 > Roulette.FIRE_TICK);
        return start;
    }

    private static JsonObject json(String path) throws IOException {
        try (var stream = DealerResourcesTest.class.getResourceAsStream(ROOT + path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
