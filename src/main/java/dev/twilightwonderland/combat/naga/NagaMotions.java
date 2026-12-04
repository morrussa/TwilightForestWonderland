package dev.twilightwonderland.combat.naga;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.world.phys.Vec3;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** A shared, renderer-independent sampler; both sides load the same retargeted backbone. */
public final class NagaMotions {
    private static final Map<String, Clip> CLIPS = load();
    private static final double[] IDLE_LIFT = {1.5, 0.7, 0.15};
    private record Frame(double time, Vec3[] points, Vec3 direction) {}
    private record Clip(double duration, Frame[] frames) {}
    public record Pose(Vec3[] points, Vec3 direction) {}

    private NagaMotions() {}

    public static Pose sample(NagaAction action, double progress, int count) {
        Clip clip = CLIPS.get(action.burrow() ? NagaAction.IDLE.clip : action.clip);
        double time = Math.max(0, Math.min(1, progress)) * clip.duration;
        Frame a = clip.frames[0], b = a;
        for (Frame frame : clip.frames) {
            b = frame;
            if (frame.time >= time) break;
            a = frame;
        }
        double f = a == b ? 0 : Math.max(0, Math.min(1, (time - a.time) / (b.time - a.time)));
        Vec3[] points = new Vec3[count + 1];
        for (int i = 0; i <= count; i++) {
            points[i] = a.points[i].lerp(b.points[i], f);
            // Give the antlered forest serpent a more upright resting silhouette.
            // This is shared with hit detection; it is never a client-only head offset.
            if (action == NagaAction.IDLE && count >= 6 && i < 3) {
                double lift = IDLE_LIFT[i] * (count >= 9 ? 1 : 0.65);
                points[i] = points[i].add(0, lift, 0);
            }
            // A shed snake has lost the rear support of the original long rig.
            // Lower the remaining neck toward the ground instead of leaving a floating stump.
            if (count <= 5 && action != NagaAction.ERUPT) {
                double u = i / (double) count;
                points[i] = new Vec3(points[i].x, Math.min(points[i].y, 1.6 * (1 - u) + 0.98 * u), points[i].z);
            }
            points[i] = points[i].scale(NagaDimensions.SCALE);
        }
        Vec3 direction = a.direction.lerp(b.direction, f);
        if (action == NagaAction.IDLE && count >= 6) direction = direction.multiply(1, 0.2, 1);
        return new Pose(points, direction.normalize());
    }

    public static List<NagaCombat.PartPose> worldPoses(NagaAction action, double progress, int count,
                                                       Vec3 root, float yaw) {
        Pose local = sample(action, progress, count);
        float radians = (float) Math.toRadians(-yaw);
        List<NagaCombat.PartPose> result = new ArrayList<>();
        for (int part = 0; part <= count; part++) {
            Vec3 center = local.points()[part].yRot(radians).add(root);
            Vec3 direction = (part == 0 ? local.direction()
                    : local.points()[part - 1].subtract(local.points()[part]).normalize()).yRot(radians);
            result.add(NagaBurrow.oriented(center, direction, 0));
        }
        return result;
    }

    private static Map<String, Clip> load() {
        try (var input = new InputStreamReader(Objects.requireNonNull(NagaMotions.class.getResourceAsStream(
                "/data/twilight_wonderland/naga/motions.json")), StandardCharsets.UTF_8)) {
            JsonObject clips = JsonParser.parseReader(input).getAsJsonObject().getAsJsonObject("clips");
            Map<String, Clip> result = new HashMap<>();
            clips.entrySet().forEach(entry -> {
                JsonObject object = entry.getValue().getAsJsonObject();
                JsonArray data = object.getAsJsonArray("frames");
                Frame[] frames = new Frame[data.size()];
                for (int i = 0; i < frames.length; i++) {
                    JsonObject frame = data.get(i).getAsJsonObject();
                    JsonArray positions = frame.getAsJsonArray("points");
                    Vec3[] points = new Vec3[positions.size()];
                    for (int j = 0; j < points.length; j++) points[j] = vec(positions.get(j).getAsJsonArray());
                    frames[i] = new Frame(frame.get("t").getAsDouble(), points, vec(frame.getAsJsonArray("headDirection")));
                }
                result.put(entry.getKey(), new Clip(object.get("duration").getAsDouble(), frames));
            });
            return Map.copyOf(result);
        } catch (Exception exception) {
            throw new IllegalStateException("Could not load Naga motion data", exception);
        }
    }

    private static Vec3 vec(JsonArray array) {
        return new Vec3(array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble());
    }
}
