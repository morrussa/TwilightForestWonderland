package dev.twilightwonderland.combat.naga;

import com.google.gson.*;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** The entire spine and the root come from one source clock, including recovery and locomotion. */
public final class NagaSourceMotion {
    public record Frame(List<Vec3> points, Vec3 head, Vec3 root, double jaw) {}
    private record Clip(int entry, int source, int exit, List<Frame> frames,float endYaw,Vec3 endOffset) {
        Frame at(double age) {
            double index = Mth.clamp((age - entry) / source, 0, 1) * (frames.size() - 1);
            int lo = (int) index, hi = Math.min(lo + 1, frames.size() - 1);
            double t = index - lo;
            Frame a = frames.get(lo), b = frames.get(hi);
            List<Vec3> points = new ArrayList<>();
            for (int i = 0; i < 13; i++) points.add(a.points.get(i).lerp(b.points.get(i), t));
            return new Frame(List.copyOf(points), a.head.lerp(b.head, t).normalize(), a.root.lerp(b.root, t),
                    Mth.lerp(t, a.jaw, b.jaw));
        }
    }
    private static final Map<NagaAction, Clip> CLIPS = load();
    private NagaSourceMotion() {}
    public static boolean supports(NagaAction action, int count) { return CLIPS.containsKey(action); }
    public static double maximumStep(NagaAction action, int count) {
        return action == NagaAction.SCATTER || action == NagaAction.CHARGE ? 8 : 6;
    }
    public static int entry(NagaAction action) { return CLIPS.get(action).entry; }
    public static int sourceEnd(NagaAction action) { var c = CLIPS.get(action); return c.entry + c.source; }
    public static Frame frame(NagaAction action, double age) { return CLIPS.get(action).at(age); }
    public static float endYaw(NagaAction action){return CLIPS.get(action).endYaw;}
    public static Vec3 endOffset(NagaAction action){return CLIPS.get(action).endOffset;}
    public static Frame idle(double age) {
        var c = CLIPS.get(NagaAction.IDLE);
        return c.at(age % c.source);
    }
    public static double jaw(NagaAction action, double age) {
        var c = CLIPS.get(action);
        if (action == NagaAction.IDLE) return idle(age).jaw;
        double weight = NagaRig.smooth(age / Math.max(1, c.entry));
        double jaw = Mth.lerp(weight, idle(0).jaw, c.at(age).jaw);
        return age > c.entry + c.source
                ? Mth.lerp(NagaRig.smooth((age - c.entry - c.source) / c.exit), jaw, idle(0).jaw) : jaw;
    }
    private static Vec3 vector(JsonArray array) {
        Vec3 v = new Vec3(array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble());
        if (!Double.isFinite(v.lengthSqr())) throw new IllegalStateException("Nonfinite source motion");
        return v;
    }
    private static Map<NagaAction, Clip> load() {
        String path = "/data/twilight_wonderland/naga/najarala_body.json";
        try (var stream = Objects.requireNonNull(NagaSourceMotion.class.getResourceAsStream(path), path);
             var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            JsonObject data = JsonParser.parseReader(reader).getAsJsonObject();
            if (data.get("format").getAsInt() != 4) throw new IllegalStateException("Wrong full-body motion format");
            Map<NagaAction, Clip> clips = new EnumMap<>(NagaAction.class);
            for (var entry : data.getAsJsonObject("clips").entrySet()) {
                NagaAction action = NagaAction.valueOf(entry.getKey());
                JsonObject c = entry.getValue().getAsJsonObject();
                int in = c.get("entry").getAsInt(), source = c.get("sourceTicks").getAsInt(), out = c.get("exit").getAsInt();
                if (source <= 0 || action != NagaAction.IDLE && (in + source + out != action.duration
                        || c.get("event").getAsInt() != action.eventTick()
                        || c.get("damage").getAsFloat() != action.damage))
                    throw new IllegalStateException("Motion clock differs from gameplay: " + action);
                for (int tick = 0; tick <= action.duration; tick++) {
                    boolean active = false;
                    for (var window : c.getAsJsonArray("windows")) {
                        JsonArray w = window.getAsJsonArray();
                        active |= tick >= w.get(0).getAsInt() && tick < w.get(1).getAsInt();
                    }
                    if (active != action.active(tick)) throw new IllegalStateException("Contact window mismatch " + action);
                }
                List<Frame> frames = new ArrayList<>();
                for (var value : c.getAsJsonArray("frames")) {
                    JsonObject f = value.getAsJsonObject();
                    List<Vec3> points = new ArrayList<>();
                    for (var v : f.getAsJsonArray("points")) points.add(vector(v.getAsJsonArray()));
                    double jaw = f.get("jaw").getAsDouble();
                    if (points.size() != 13 || !Double.isFinite(jaw)) throw new IllegalStateException("Invalid source frame");
                    frames.add(new Frame(List.copyOf(points), vector(f.getAsJsonArray("head")).normalize(),
                            vector(f.getAsJsonArray("root")), jaw));
                }
                if (frames.size() != source * 3 + 1) throw new IllegalStateException("Missing full-body samples");
                float endYaw=c.get("endYaw").getAsFloat();
                if(!Float.isFinite(endYaw))throw new IllegalStateException("Invalid end heading");
                clips.put(action, new Clip(in, source, out, List.copyOf(frames),endYaw,vector(c.getAsJsonArray("endOffset"))));
            }
            for (var action : NagaAction.values())
                if (action != NagaAction.AIR_HUNT && action != NagaAction.RETRACT_EXIT && !action.concealed() && !clips.containsKey(action))
                    throw new IllegalStateException("Missing action source: " + action);
            return Map.copyOf(clips);
        } catch (Exception e) { throw new IllegalStateException("Cannot load full-body Najarala motions", e); }
    }
}
