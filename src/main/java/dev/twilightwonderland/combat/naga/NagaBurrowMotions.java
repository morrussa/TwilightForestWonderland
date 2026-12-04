package dev.twilightwonderland.combat.naga;

import com.google.gson.*;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Source-authored dig and emergence bookend a procedural, hit-point-controlled leap. */
public final class NagaBurrowMotions {
    private record Frame(double tick, Vec3[] points, Vec3[] ups, Vec3 head) {}
    private record Clip(double duration, double peak, Frame[] frames) {}
    private static final Map<String, Clip> CLIPS = load();
    private NagaBurrowMotions() {}
    public static double peakTick(NagaAction action) { return NagaBurrow.PEAK; }
    public static List<NagaCombat.PartPose> sample(NagaAction action, double tick, int count) {
        Vec3 target=action==NagaAction.BURROW_VERTICAL?new Vec3(3,24,2):new Vec3(12,24,0);
        Vec3 horizontal=target.multiply(1,0,1);
        var plan=new NagaBurrow.Plan(Vec3.ZERO,target,horizontal.add(horizontal.normalize().scale(12)),action);
        return sequence(rest(Vec3.ZERO,0,count),plan,tick,count);
    }
    public static List<NagaCombat.PartPose> sequence(List<NagaCombat.PartPose> initial,NagaBurrow.Plan plan,double tick,int count) {
        if(tick<NagaBurrow.LOCK)return enter(initial,tick,count);
        if(tick<NagaBurrow.LAUNCH) {
            var exit=plan.poses(NagaBurrow.LAUNCH,count);
            Vec3 buried=enter(initial,NagaBurrow.LOCK,count).get(0).center();
            Vec3 offset=buried.subtract(exit.get(0).center()).scale(1-NagaBurrow.smooth(
                    (tick-NagaBurrow.LOCK)/(NagaBurrow.LAUNCH-NagaBurrow.LOCK)));
            // Both complete chains are invisible at LOCK. Reorient in the underground tunnel,
            // then translate the outgoing curve up. Blending opposite links collapses the chain.
            return exit.stream().map(p->new NagaCombat.PartPose(p.center().add(offset),p.yaw(),p.pitch(),p.roll())).toList();
        }
        if(tick<NagaBurrow.EMERGE)return plan.poses(tick,count);
        return recover(plan,tick,count);
    }
    public static List<NagaCombat.PartPose> recover(NagaBurrow.Plan plan,double tick,int count) {
        double progress=Mth.clamp((tick-NagaBurrow.EMERGE)/(NagaBurrow.RECOVER-NagaBurrow.EMERGE),0,1);
        var source=raw("emerge",progress,count);
        Vec3 end=raw("emerge",1,count).get(0).center().multiply(1,0,1);
        List<NagaCombat.PartPose> result=new ArrayList<>();
        Quaterniond rotation=new Quaterniond().rotationY(Math.toRadians(-plan.yaw()));
        for(var p:source) {
            Vec3 point=p.center().subtract(end).yRot(-plan.yaw()*Mth.DEG_TO_RAD).add(plan.landing());
            result.add(NagaPoseSolver.pose(point,new Quaterniond(rotation).mul(NagaPoseSolver.orientation(p))));
        }
        if(tick>NagaBurrow.RECOVER)
            return blend(result,rest(plan.landing(),plan.yaw(),count),
                    NagaBurrow.smooth(Mth.clamp((tick-NagaBurrow.RECOVER)/NagaBurrow.SETTLE,0,1)));
        return result;
    }
    public static List<NagaCombat.PartPose> rest(Vec3 origin,float yaw,int count) {
        var idle=NagaMotions.sample(NagaAction.IDLE,0,count);
        List<NagaCombat.PartPose> rest=new ArrayList<>();
        for(int i=0;i<=count;i++){
            Vec3 dir=(i==0?idle.direction():idle.points()[i-1].subtract(idle.points()[i])).yRot(-yaw*Mth.DEG_TO_RAD);
            rest.add(NagaBurrow.oriented(idle.points()[i].yRot(-yaw*Mth.DEG_TO_RAD).add(origin),dir,0));
        }
        return NagaPoseSolver.solve(rest,List.of());
    }
    public static List<NagaCombat.PartPose> enter(List<NagaCombat.PartPose> initial,double tick,int count) {
        if(tick<=0)return List.copyOf(initial.subList(0,count+1));
        var source=raw("dive",tick/NagaBurrow.LOCK,count);
        var baseline=raw("dive",0,count);
        Quaterniond alignment=new Quaterniond().rotationY(Math.toRadians(-initial.get(0).yaw()+baseline.get(0).yaw()));
        List<NagaCombat.PartPose> result=new ArrayList<>();
        for(int i=0;i<=count;i++){
            Vec3 delta=source.get(i).center().subtract(baseline.get(i).center());
            Vector3d shift=alignment.transform(new Vector3d(delta.x,delta.y,delta.z));
            Quaterniond change=new Quaterniond(alignment).mul(NagaPoseSolver.orientation(source.get(i)))
                    .mul(NagaPoseSolver.orientation(baseline.get(i)).invert()).mul(new Quaterniond(alignment).invert())
                    .mul(NagaPoseSolver.orientation(initial.get(i)));
            result.add(NagaPoseSolver.pose(initial.get(i).center().add(shift.x,shift.y,shift.z),change));
        }
        return result;
    }
    public static List<NagaCombat.PartPose> blend(List<NagaCombat.PartPose>a,List<NagaCombat.PartPose>b,double f) {
        List<NagaCombat.PartPose> result=new ArrayList<>();
        for(int i=0;i<a.size();i++)result.add(a.get(i).lerp(b.get(i),f));
        return result;
    }
    private static List<NagaCombat.PartPose> raw(String name,double progress, int count) {
        Clip clip = CLIPS.get(name);
        double time = Mth.clamp(progress, 0, 1) * clip.duration;
        Frame a = clip.frames[0], b = a;
        for (Frame frame : clip.frames) { b = frame; if (frame.tick >= time) break; a = frame; }
        double mix = a == b ? 0 : (time - a.tick) / (b.tick - a.tick);
        List<NagaCombat.PartPose> parts = new ArrayList<>();
        for (int i = 0; i <= count; i++) {
            Vec3 point = a.points[i].lerp(b.points[i], mix);
            Vec3 forward = i == 0 ? a.head.lerp(b.head, mix)
                    : a.points[i - 1].lerp(b.points[i - 1], mix).subtract(point);
            forward = forward.normalize();
            float yaw = (float) Math.toDegrees(Math.atan2(-forward.x, forward.z));
            float pitch = (float) -Math.toDegrees(Math.atan2(forward.y, forward.horizontalDistance()));
            Vec3 up = a.ups[i].lerp(b.ups[i], mix).normalize();
            Vector3d localUp = new Quaterniond().rotationY(Math.toRadians(-yaw)).rotateX(Math.toRadians(pitch))
                    .invert().transform(new Vector3d(up.x, up.y, up.z));
            float roll = (float) Math.toDegrees(Math.atan2(-localUp.x, localUp.y));
            parts.add(new NagaCombat.PartPose(point, yaw, pitch, roll));
        }
        return parts;
    }
    private static Vec3 vec(JsonArray array) {
        return new Vec3(array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble());
    }
    private static Vec3[] vectors(JsonArray array) {
        Vec3[] values = new Vec3[array.size()];
        for (int i=0;i<values.length;i++) values[i]=vec(array.get(i).getAsJsonArray());
        return values;
    }
    private static Map<String,Clip> load() {
        try (var reader = new InputStreamReader(Objects.requireNonNull(NagaBurrowMotions.class.getResourceAsStream(
                "/data/twilight_wonderland/naga/burrow_motions.json")), StandardCharsets.UTF_8)) {
            Map<String,Clip> clips = new HashMap<>();
            JsonObject source = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("clips");
            source.entrySet().forEach(entry -> {
                JsonObject c=entry.getValue().getAsJsonObject();
                JsonArray jsonFrames=c.getAsJsonArray("frames");
                Frame[] frames=new Frame[jsonFrames.size()];
                for(int i=0;i<frames.length;i++){
                    JsonObject f=jsonFrames.get(i).getAsJsonObject();
                    frames[i]=new Frame(f.get("t").getAsDouble(),vectors(f.getAsJsonArray("points")),
                            vectors(f.getAsJsonArray("ups")),vec(f.getAsJsonArray("headDirection")));
                }
                clips.put(entry.getKey(),new Clip(c.get("duration").getAsDouble(),c.get("peakTime").getAsDouble(),frames));
            });
            return Map.copyOf(clips);
        } catch (Exception error) { throw new IllegalStateException("Unable to load source Naga burrow motions",error); }
    }
}
