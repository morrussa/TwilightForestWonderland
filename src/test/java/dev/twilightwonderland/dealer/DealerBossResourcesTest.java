package dev.twilightwonderland.dealer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.util.JsonUtil;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DealerBossResourcesTest {
    private static final String ROOT = "/assets/twilight_wonderland/";

    @Test
    void geckoLibCanBakeBossRigAndAllCombatActions() throws IOException {
        var model = JsonUtil.GEO_GSON.fromJson(json("geo/dealer_boss.geo.json"), Model.class);
        var tree = GeometryTree.fromModel(model);
        var rig = BakedModelFactory.DEFAULT_FACTORY.constructGeoModel(tree);
        var clips = json("animations/dealer_boss.animation.json").getAsJsonObject("animations");
        var motion = JsonUtil.GEO_GSON.fromJson(clips, BakedAnimations.class);
        assertEquals(clips.keySet(), motion.animations().keySet());

        var used = new HashSet<String>();
        for (var action : DealerBossAction.values()) {
            used.add(action.animationName);
            var clip = motion.getAnimation(action.animationName);
            assertNotNull(clip, action.animationName);
            if (action.durationTicks > 0) {
                assertEquals(action.durationTicks, clip.length(), 0.001, action.animationName);
            }
        }
        for (String locomotion : List.of("animation.dealer_boss.walk", "animation.dealer_boss.strafe")) {
            used.add(locomotion);
            assertNotNull(motion.getAnimation(locomotion), locomotion);
        }
        assertEquals(used, clips.keySet());

        for (var clip : motion.animations().values()) {
            assertTrue(clip.boneAnimations().length > 0, clip.name());
            for (var track : clip.boneAnimations()) {
                assertTrue(rig.getBone(track.boneName()).isPresent(),
                        clip.name() + " references missing bone " + track.boneName());
            }
        }

        for (String required : List.of(
                "hips", "left_leg", "left_shin", "right_leg", "right_shin",
                "torso", "head", "jaw", "hat", "hat_card", "bowtie",
                "coat_tail_back", "coat_tail_left", "coat_tail_right",
                "right_arm", "right_forearm", "right_hand", "pistol", "cylinder",
                "left_arm", "left_forearm", "left_hand", "card_fan")) {
            assertTrue(rig.getBone(required).isPresent(), "Missing boss bone: " + required);
        }
    }

    @Test
    void bossKeyframesAreOrderedNumericAndBounded() throws IOException {
        var clips = json("animations/dealer_boss.animation.json").getAsJsonObject("animations");
        clips.entrySet().forEach(entry -> {
            var clip = entry.getValue().getAsJsonObject();
            double length = clip.get("animation_length").getAsDouble();
            for (var bone : clip.getAsJsonObject("bones").entrySet()) {
                for (var channel : bone.getValue().getAsJsonObject().entrySet()) {
                    double last = -1;
                    for (var key : channel.getValue().getAsJsonObject().entrySet()) {
                        String label = entry.getKey() + "/" + bone.getKey() + "/" + key.getKey();
                        double t = Double.parseDouble(key.getKey());
                        assertTrue(t >= 0 && t > last && t <= length + 1e-6, label);
                        last = t;
                        var vector = key.getValue().getAsJsonObject().getAsJsonArray("vector");
                        assertEquals(3, vector.size(), label);
                        for (var axis : vector) {
                            assertTrue(axis.getAsJsonPrimitive().isNumber() && Double.isFinite(axis.getAsDouble()), label);
                        }
                    }
                }
            }
        });
    }

    private static JsonObject json(String path) throws IOException {
        try (var stream = DealerBossResourcesTest.class.getResourceAsStream(ROOT + path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
