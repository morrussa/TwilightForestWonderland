package dev.twilightwonderland.combat.naga;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

/**
 * Whole-spine retargeting. Source root displacement, tail, neck and jaw share one clock.
 * Terrain adaptation operates on belly clearance, never on a frozen "rear half".
 */
public final class NagaRig {
    public static final double LINK = 3;
    @FunctionalInterface public interface Surface {
        double height(double x,double z);
        default double support(double x,double z,double rx,double rz){return height(x,z);}
    }
    private NagaRig() {}
    public static Vec3 forward(float yaw) {
        double r = Math.toRadians(yaw);
        return new Vec3(-Math.sin(r), 0, Math.cos(r));
    }
    public static Vec3 rotate(Vec3 p, float yaw) {
        double r = Math.toRadians(yaw);
        return new Vec3(p.x * Math.cos(r) - p.z * Math.sin(r), p.y, p.x * Math.sin(r) + p.z * Math.cos(r));
    }
    public static int shoulder(int count) { return Math.min(4, Math.max(1, count - 1)); }
    public static double smooth(double t) { t = Mth.clamp(t, 0, 1); return t * t * (3 - 2 * t); }
    public static NagaCombat.PartPose pose(Vec3 p, Vec3 direction) {
        return new NagaCombat.PartPose(p, (float) Math.toDegrees(Math.atan2(-direction.x, direction.z)),
                (float) -Math.toDegrees(Math.atan2(direction.y, direction.horizontalDistance())));
    }
    static Vec3 direction(NagaCombat.PartPose pose) {
        double pitch = Math.toRadians(pose.pitch());
        return forward(pose.yaw()).scale(Math.cos(pitch)).add(0, -Math.sin(pitch), 0);
    }
    /** Near vertical the projection loses its heading; the route supplies it instead. */
    static Vec3 stableLook(Vec3 look,Vec3 forward) {
        Vec3 flat=look.multiply(1,0,1);
        double length=flat.length();
        Vec3 projected=forward.lerp(flat.normalize(),smooth((length-.08)/.32)).normalize();
        if(projected.lengthSqr()<.5)projected=forward;
        return projected.scale(Math.max(.001,length)).add(0,look.y,0).normalize();
    }
    public static List<NagaCombat.PartPose> orient(List<Vec3> points, Vec3 look) {
        return orient(points, pose(points.get(0), look), null);
    }
    static List<NagaCombat.PartPose> orient(List<Vec3> points, NagaCombat.PartPose head, Vec3 route) {
        List<NagaCombat.PartPose> result = new ArrayList<>(points.size());
        result.add(head);
        for (int i = 1; i < points.size(); i++) {
            Vec3 direction = i == points.size() - 1 ? points.get(i - 1).subtract(points.get(i))
                    : points.get(i - 1).subtract(points.get(i + 1));
            result.add(pose(points.get(i), route == null ? direction : stableLook(direction.normalize(), route)));
        }
        return List.copyOf(result);
    }
    /** Low vertebrae follow terrain; elevated vertebrae preserve the source arch continuously. */
    private static List<NagaCombat.PartPose> fromFrame(NagaSourceMotion.Frame frame, Vec3 root, float yaw, int count,
                                                      double rootScale, Surface surface) {
        Vec3 sourceRoot = frame.root();
        List<Vec3> points = new ArrayList<>();
        double remnantBase = count < 6 ? frame.points().subList(0,count+1).stream().mapToDouble(p->p.y).min().orElse(0) : 0;
        for (int i = 0; i <= count; i++) {
            Vec3 local = frame.points().get(i).subtract(sourceRoot).add(sourceRoot.scale(rootScale));
            // A severed neck remains a compact animal resting on its last surviving vertebra.
            if (count < 6) local = new Vec3(local.x, (local.y - remnantBase) * .35, local.z);
            Vec3 p = root.add(rotate(local, yaw));
            double floor = surface.height(p.x, p.z);
            if (!Double.isFinite(floor)) return List.of();
            double lift = Math.max(0, local.y - 1.55);
            points.add(new Vec3(p.x, floor + NagaDimensions.height(i) + lift, p.z));
        }
        return fit(points, rotate(frame.head(), yaw), surface);
    }
    static List<NagaCombat.PartPose> fit(List<Vec3> points, Vec3 look, Surface surface) {
        double[] floors = new double[points.size()];
        for (int i = 0; i < floors.length; i++) {
            floors[i] = surface.height(points.get(i).x, points.get(i).z);
            if (!Double.isFinite(floors[i])) return List.of();
        }
        // Preserve the source lateral path and smooth the belly, including tilted cube clearance.
        for (int pass = 0; pass < 10; pass++) {
            boolean adjusted = false;
            var oriented = orient(points, look);
            for (int i = 0; i < points.size(); i++) {
                Vec3 p = points.get(i);
                var box=NagaDimensions.box(oriented.get(i),i,false);
                double bottom = box.boundsMin().y;
                double floor = surface.support(p.x,p.z,(box.boundsMax().x-box.boundsMin().x)/2,
                        (box.boundsMax().z-box.boundsMin().z)/2);
                if(!Double.isFinite(floor))return List.of();
                floors[i]=floor;
                if (bottom < floor + .119) {
                    points.set(i, p.add(0, floor + .12 - bottom, 0));
                    adjusted = true;
                }
            }
            // Distribute an uphill contact to adjacent joints instead of stretching one link.
            for(int i=1;i<points.size();i++){
                Vec3 a=points.get(i-1),b=points.get(i);
                double horizontal=a.subtract(b).horizontalDistance();
                double vertical=Math.sqrt(Math.max(.25,3.8*3.8-horizontal*horizontal));
                if(a.y-b.y>vertical){
                    points.set(i,new Vec3(b.x,a.y-vertical,b.z));
                    adjusted = true;
                }else if(b.y-a.y>vertical){
                    points.set(i-1,new Vec3(a.x,b.y-vertical,a.z));
                    adjusted = true;
                }
            }
            if (!adjusted) break;
        }
        var fitted = orient(points, look);
        double clearance = Double.POSITIVE_INFINITY;
        for (int i = 0; i < fitted.size(); i++)
            clearance = Math.min(clearance, NagaDimensions.box(fitted.get(i),i,false).boundsMin().y - floors[i]);
        // A final rigid contact correction cannot change any joint angle or stretch the spine.
        double contactShift = Math.max(0,.04 - clearance);
        return fitted.stream().map(p -> new NagaCombat.PartPose(p.center().add(0,contactShift,0),p.yaw(),p.pitch())).toList();
    }
    /** Carry the source flex through the live travelling spine, including the loaded rear. */
    static List<NagaCombat.PartPose> stanceAction(List<NagaCombat.PartPose> start, NagaAction action,
                                                  int age, float yaw, Surface surface, Vec3 aim) {
        return stanceAction(start,action,age,yaw,surface,aim,1);
    }
    static List<NagaCombat.PartPose> stanceAction(List<NagaCombat.PartPose> start, NagaAction action,
                                                  int age, float yaw, Surface surface, Vec3 aim, double amplitude) {
        return stanceAction(start, action, age, yaw, surface, aim, amplitude, 1.0);
    }
    static List<NagaCombat.PartPose> stanceAction(List<NagaCombat.PartPose> start, NagaAction action,
                                                  int age, float yaw, Surface surface, Vec3 aim, double amplitude, double rearWeight) {
        if (age <= 0 || age >= action.duration) return start;
        int entry=NagaSourceMotion.entry(action),end=NagaSourceMotion.sourceEnd(action);
        var base=NagaSourceMotion.frame(action,entry);
        var frame=NagaSourceMotion.frame(action,age);
        boolean bite=action==NagaAction.BITE||action==NagaAction.DOUBLE_BITE;
        double fade=1-smooth((age-end)/(double)Math.max(1,action.duration-end));
        double enter=smooth(age/(double)entry);
        Vec3 headDelta=frame.points().get(0).subtract(base.points().get(0));
        Vec3 correction=Vec3.ZERO;
        if(bite){
            var contact=NagaSourceMotion.frame(action,action.activeStart+3);
            Vec3 expected=start.get(0).center().add(rotate(contact.points().get(0).subtract(base.points().get(0)),yaw)
                    .scale(.92*amplitude));
            Vec3 flat=aim.subtract(expected).multiply(1,0,1);
            if(flat.lengthSqr()>3*3)flat=flat.normalize().scale(3);
            double track=smooth((age-entry)/(double)(action.activeStart-entry))
                    *(1-smooth((age-action.lastActiveTick())/16.0));
            correction=flat.scale(track);
        }
        List<Vec3> points=new ArrayList<>();
        for(int i=0;i<start.size();i++){
            double along=i/(double)Math.max(1,start.size()-1);
            double rearScale=rearWeight>=.99?1.0:Mth.lerp(smooth((along-.22)/.40),1.0,rearWeight);
            double body=smooth(along*2.4)*rearScale;
            Vec3 origin=start.get(i).center();
            Vec3 delta=frame.points().get(i).subtract(base.points().get(i));
            double lift=Math.max(0,frame.points().get(i).y-1.55)-Math.max(0,base.points().get(i).y-1.55);
            double drive=bite?Mth.clamp(headDelta.z,-3,7)*body*(.56-.13*along):0;
            Vec3 displacement=rotate(new Vec3(delta.x*(.92-.44*along)*rearScale,lift*(bite?.64:.5)*rearScale,
                    (delta.z*(.92-.38*along))*rearScale+drive),yaw).scale((bite?amplitude:1)*fade);
            points.add(origin.add(displacement).add(correction.scale((1-.8*smooth(along))*rearScale)));
        }
        constrainStance(start,points);
        Vec3 neck=points.get(0).subtract(points.get(1));
        Vec3 look=direction(start.get(0)).lerp(rotate(frame.head(),yaw),enter*fade).normalize();
        if(bite){
            // Yaw stays tied to the loaded neck. Keep the native pitch for the jaw/strike arc.
            float wanted=pose(Vec3.ZERO,look).yaw(),aligned=pose(Vec3.ZERO,neck).yaw();
            float clamped=aligned+Mth.clamp(Mth.wrapDegrees(wanted-aligned),-43,43);
            look=forward(clamped).scale(look.horizontalDistance()).add(0,look.y,0);
            look=direction(start.get(0)).lerp(look,enter*fade).normalize();
        }
        return fit(points,look,surface);
    }

    private static void constrainStance(List<NagaCombat.PartPose> start,List<Vec3> points){
        // Solve both sides of a link, on alternating sweeps. No fixed shoulder seam.
        for(int pass=0;pass<12;pass++)for(int link=1;link<points.size();link++){
            int b=pass%2==0?link:points.size()-link,a=b-1;
            Vec3 p=points.get(a),q=points.get(b),delta=q.subtract(p);
            double rest=start.get(a).center().distanceTo(start.get(b).center());
            double length=delta.length();
            double limit=Mth.clamp(length,Math.min(rest,2.45),Math.max(rest,3.22));
            if(length<1e-5)continue;
            Vec3 error=delta.scale((length-limit)/length*.5);
            points.set(a,p.add(error));points.set(b,q.subtract(error));
        }
    }
    public static List<NagaCombat.PartPose> idle(Vec3 root, float yaw, int count, double age, Surface surface) {
        return fromFrame(NagaSourceMotion.idle(age), root, yaw, count, 0, surface);
    }
    public static List<NagaCombat.PartPose> spawn(Vec3 headRoot, float yaw, int count, int side, Surface surface) {
        Vec3 head = NagaSourceMotion.idle(0).points().get(0).multiply(1, 0, 1);
        return idle(headRoot.subtract(rotate(head, yaw)), yaw, count, 0, surface);
    }
    public static List<NagaCombat.PartPose> action(List<NagaCombat.PartPose> start, NagaAction action,
                                                  double age, float yaw, int side) {
        Vec3 origin = rootFromIdle(start, yaw);
        return action(start, action, age, yaw, origin, 1, (x,z) -> origin.y);
    }
    public static Vec3 rootFromIdle(List<NagaCombat.PartPose> poses, float yaw) {
        // Pelvis landmark is substantially less sensitive to neck elevation than the head.
        int anchor = Math.min(7, poses.size() - 1);
        Vec3 p = poses.get(anchor).center().subtract(rotate(NagaSourceMotion.idle(0).points().get(anchor), yaw));
        return new Vec3(p.x, poses.get(anchor).center().y - NagaDimensions.height(anchor), p.z);
    }
    public static List<NagaCombat.PartPose> action(List<NagaCombat.PartPose> start, NagaAction action, double age,
                                                  float yaw, Vec3 origin, double rootScale, Surface surface) {
        return action(start,action,age,yaw,origin,rootScale,surface,null);
    }
    public static List<NagaCombat.PartPose> action(List<NagaCombat.PartPose> start, NagaAction action, double age,
                                                  float yaw, Vec3 origin, double rootScale, Surface surface, Vec3 aim) {
        if (age <= 0) return start;
        var frame = NagaSourceMotion.frame(action, age);
        var desired = fromFrame(frame, origin, yaw, start.size() - 1, rootScale, surface);
        if (desired.isEmpty()) return desired;
        int entry = NagaSourceMotion.entry(action), sourceEnd = NagaSourceMotion.sourceEnd(action);
        // A turning attack ends facing its actual new heading. Never pull it back through
        // the coil to the original neutral pose; OBSERVE owns the next transition.
        if (action == NagaAction.TAIL && age >= sourceEnd) return desired;
        if (aim != null && (action == NagaAction.BITE || action == NagaAction.DOUBLE_BITE)) {
            // Bounded motion warping: distribute target correction over the entire live spine.
            // The root is untouched. Aim is frozen by the controller before contact begins.
            var contact = NagaSourceMotion.frame(action,action.activeStart + 5);
            Vec3 expected = origin.add(rotate(contact.points().get(0),yaw));
            Vec3 correction = aim.subtract(expected).multiply(1,0,1);
            if (correction.length() > 2.25) correction = correction.normalize().scale(2.25);
            var contactPose=fromFrame(contact,origin,yaw,start.size()-1,rootScale,surface);
            if(!contactPose.isEmpty())correction=correction.add(0,Mth.clamp(aim.y+1.3-contactPose.get(0).center().y,-2,2),0);
            double weight = smooth((age-entry)/Math.max(1,action.activeStart-entry));
            if (age > action.lastActiveTick()) weight *= 1-smooth((age-action.lastActiveTick())/14);
            List<Vec3> points = new ArrayList<>();
            for (int i = 0; i < desired.size(); i++)
                points.add(desired.get(i).center().add(correction.scale(weight*Math.exp(-i*.38))));
            Vec3 look = rotate(frame.head(),yaw);
            desired = fit(points,look,surface);
        }
        if (age < entry) return blend(start, desired, smooth(age / entry), surface);
        if (age > sourceEnd) {
            Vec3 endRoot = origin.add(rotate(NagaSourceMotion.endOffset(action).scale(rootScale), yaw));
            var idle = idle(endRoot, yaw+NagaSourceMotion.endYaw(action), start.size() - 1, 0, surface);
            if (idle.isEmpty()) return idle;
            return blend(desired, idle, smooth((age - sourceEnd) / (action.duration - sourceEnd)), surface);
        }
        return desired;
    }
    public static List<NagaCombat.PartPose> observe(List<NagaCombat.PartPose> start, double age,
                                                   float yaw, Vec3 origin, Surface surface) {
        // Hold the actual ending, including the coil; only add native breathing displacement.
        // Source turning is a separate action, never a yaw ramp applied to this neutral pose.
        var first=NagaSourceMotion.idle(0);
        var breath=NagaSourceMotion.idle(age);
        List<Vec3> points=new ArrayList<>();
        for(int i=0;i<start.size();i++)
            points.add(start.get(i).center().add(rotate(breath.points().get(i).subtract(first.points().get(i)),yaw)));
        var head=start.get(0);
        Vec3 look=forward(head.yaw()).scale(Math.cos(Math.toRadians(head.pitch())))
                .add(0,-Math.sin(Math.toRadians(head.pitch())),0);
        return fit(points,look,surface);
    }
    public record Placement(Vec3 root,float yaw){}
    /** Fit the whole current coil to neutral without changing any current pose. */
    public static Placement idlePlacement(List<NagaCombat.PartPose> poses,double groundY) {
        var source=NagaSourceMotion.idle(0).points();
        Vec3 a=Vec3.ZERO,b=Vec3.ZERO;
        for(int i=0;i<poses.size();i++){a=a.add(source.get(i));b=b.add(poses.get(i).center());}
        a=a.scale(1.0/poses.size());b=b.scale(1.0/poses.size());
        double dot=0,cross=0;
        for(int i=0;i<poses.size();i++){
            Vec3 p=source.get(i).subtract(a),q=poses.get(i).center().subtract(b);
            dot+=p.x*q.x+p.z*q.z;cross+=p.x*q.z-p.z*q.x;
        }
        float yaw=(float)Math.toDegrees(Math.atan2(cross,dot));
        Vec3 offset=b.subtract(rotate(a,yaw));
        return new Placement(new Vec3(offset.x,groundY,offset.z),yaw);
    }
    /** Native burrowing/emergence retains source vertical motion and intentionally crosses soil. */
    public static List<NagaCombat.PartPose> subterranean(List<NagaCombat.PartPose> start, NagaAction action,
                                                        double age, float yaw, Vec3 origin, Surface surface) {
        var frame=NagaSourceMotion.frame(action,age);
        List<Vec3> points=new ArrayList<>();
        for(int i=0;i<start.size();i++)points.add(origin.add(rotate(frame.points().get(i),yaw)).add(0,.7,0));
        var raw=orient(points,rotate(frame.head(),yaw));
        int entry=NagaSourceMotion.entry(action),end=NagaSourceMotion.sourceEnd(action);
        if(entry>0&&age<entry)return NagaCombat.interpolate(start,raw,smooth(age/entry));
        if(action==NagaAction.EMERGE&&age>end){
            Vec3 at=origin.add(rotate(frame.root(),yaw));
            var idle=idle(at,yaw,start.size()-1,0,surface);
            return idle.isEmpty()?raw:blend(raw,idle,smooth((age-end)/(action.duration-end)),surface);
        }
        return raw;
    }
    public static List<NagaCombat.PartPose> blend(List<NagaCombat.PartPose> from, List<NagaCombat.PartPose> to,
                                                 double weight, Surface surface) {
        if (from.size() != to.size()) return to;
        List<Vec3> points = new ArrayList<>();
        for (int i = 0; i < to.size(); i++) {
            Vec3 p = from.get(i).center().lerp(to.get(i).center(), weight);
            double floor = surface.height(p.x, p.z);
            if (!Double.isFinite(floor)) return List.of();
            points.add(new Vec3(p.x, Math.max(p.y, floor + NagaDimensions.height(i)), p.z));
        }
        var a = from.get(0); var b = to.get(0);
        var head = a.lerp(b, weight);
        Vec3 look = forward(head.yaw()).scale(Math.cos(Math.toRadians(head.pitch())))
                .add(0, -Math.sin(Math.toRadians(head.pitch())), 0);
        return fit(points, look, surface);
    }
    public static double jaw(NagaAction action, double age) { return NagaSourceMotion.jaw(action, age); }
    public static double jaw(NagaAction action, double age, int count) { return jaw(action, age); }
    public static List<NagaCombat.PartPose> settle(List<NagaCombat.PartPose> start, double progress, double floor) {
        List<Vec3> points = new ArrayList<>();
        for (int i = 0; i < start.size(); i++) {
            Vec3 p = start.get(i).center();
            points.add(new Vec3(p.x, Mth.lerp(smooth(progress), p.y, floor + NagaDimensions.height(i) + (i == 0 ? .4 : 0)), p.z));
        }
        return orient(points, points.get(0).subtract(points.get(1)));
    }
}
