package dev.twilightwonderland.client.hatter;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.client.firstperson.BondSceneRig;
import dev.twilightwonderland.client.lake.PastRabbitEmbraceTimeline;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.util.JsonUtil;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BondSceneRigTest {
    @Test
    void rimReachesHerMouthWhileTheCupStillRestsOnTheRightHand() throws IOException {
        for (String key : List.of("3.12", "3.43", "3.58")) {
            var rig = bake("mad_hatter", "embrace_tea", MadHatterTeaTimeline.DURATION_TICKS, key);
            var palm = BondSceneRig.point(rig.getBone("RightHandLocator").orElseThrow(), -0.34F, -0.17F);
            var mouth = BondSceneRig.point(rig.getBone("Head").orElseThrow(), 0.22F, -4.08F);
            var pose = MadHatterTeaTimeline.sample(Float.parseFloat(key), false);
            var base = pose.cup(palm, mouth);
            assertTrue(base.distanceTo(palm) <= MadHatterTeaTimeline.MAX_SEAT_ADJUSTMENT + 1e-6,
                    key + ": cup must not float off the hand");
            var rim = new Vec3(0, MadHatterTeaTimeline.HEIGHT, -MadHatterTeaTimeline.RIM)
                    .xRot(-pose.tilt() * Mth.DEG_TO_RAD);
            assertTrue(base.add(rim).distanceTo(mouth) < 0.005, key + ": lip contact");
            var nearRim = new Vec3(0, MadHatterTeaTimeline.HEIGHT, MadHatterTeaTimeline.RIM)
                    .xRot(-pose.tilt() * Mth.DEG_TO_RAD);
            var eye = BondSceneRig.point(rig.getBone("EyeRight").orElseThrow(), 0.3F, 0);
            assertTrue(base.add(nearRim).y < eye.y - 0.01, key + ": keep the eyes visible");
            assertTrue(base.z > mouth.z && base.y < mouth.y);
        }
    }

    @Test
    void tideClipKeepsHerSeatedAndHerLeftHandBesideThePlayersWrist() throws IOException {
        var rig = bake("sea_bunny", "listen_tide", PastRabbitEmbraceTimeline.DURATION_TICKS, "4.17");
        var hand = BondSceneRig.point(rig.getBone("LeftHandLocator").orElseThrow(), 0, 0);
        var collar = BondSceneRig.point(rig.getBone("Ruffled_Collar").orElseThrow(), 0, -0.65F);
        var wrist = PastRabbitEmbraceTimeline.sample(4.17F, false).wrist(hand, collar);
        assertEquals(0.65, collar.y, 0.03);
        assertTrue(hand.distanceTo(wrist) < 0.115);
        assertTrue(wrist.x < hand.x && wrist.y < collar.y);
    }

    /** Bake with the production Gecko loader, then evaluate only authored keys needed by the contact chain. */
    private static BakedGeoModel bake(String id, String clip, int ticks, String key) throws IOException {
        var model = JsonUtil.GEO_GSON.fromJson(json("geo/" + id + ".geo.json"), Model.class);
        var rig = BakedModelFactory.DEFAULT_FACTORY.constructGeoModel(GeometryTree.fromModel(model));
        var clips = json("animations/" + id + ".animation.json").getAsJsonObject("animations");
        String name = "animation." + id + "." + clip;
        var baked = JsonUtil.GEO_GSON.fromJson(clips, BakedAnimations.class).animations().get(name);
        assertNotNull(baked);
        assertEquals(ticks, baked.length(), 0.001);
        assertEquals(Animation.LoopType.HOLD_ON_LAST_FRAME, baked.loopType());
        for (var track : baked.boneAnimations()) assertTrue(rig.getBone(track.boneName()).isPresent(), track.boneName());
        var bones = clips.getAsJsonObject(name).getAsJsonObject("bones");
        for (String part : List.of("Waist", "Body", "AllHead", "RightArm", "RightForearm", "LeftArm", "LeftForearm")) {
            if (!bones.has(part)) continue;
            var bone = rig.getBone(part).orElseThrow();
            var data = bones.getAsJsonObject(part);
            if (data.has("position")) {
                var p = data.getAsJsonArray("position");
                bone.updatePosition(p.get(0).getAsFloat(), p.get(1).getAsFloat(), p.get(2).getAsFloat());
            }
            var rotation = data.get("rotation");
            if (rotation.isJsonObject() && !rotation.getAsJsonObject().has(key)) continue;
            var r = rotation.isJsonArray() ? rotation.getAsJsonArray() : rotation.getAsJsonObject().getAsJsonArray(key);
            bone.updateRotation(bone.getRotX() - r.get(0).getAsFloat() * Mth.DEG_TO_RAD,
                    bone.getRotY() - r.get(1).getAsFloat() * Mth.DEG_TO_RAD,
                    bone.getRotZ() + r.get(2).getAsFloat() * Mth.DEG_TO_RAD);
        }
        return rig;
    }

    private static JsonObject json(String path) throws IOException {
        try (var stream = BondSceneRigTest.class.getResourceAsStream("/assets/twilight_wonderland/" + path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
