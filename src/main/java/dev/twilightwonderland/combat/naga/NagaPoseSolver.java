package dev.twilightwonderland.combat.naga;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Matrix3d;

import java.util.ArrayList;
import java.util.List;

/** A fixed-length articulated backbone, used before server collision and after client interpolation. */
public final class NagaPoseSolver {
    public static final double LINK_LENGTH = 4;
    public static final double MAX_BEND = Math.toRadians(48);
    public static final double MAX_HEAD_BEND = Math.toRadians(55);
    private static final double MAX_TURN_PER_TICK = Math.toRadians(10);
    public static final double HEAD_CLEARANCE = 4.8;
    public static final double BODY_CLEARANCE = 3.8;
    private NagaPoseSolver() {}

    public static Quaterniond orientation(NagaCombat.PartPose pose) {
        return new Quaterniond().rotationY(Math.toRadians(-pose.yaw()))
                .rotateX(Math.toRadians(pose.pitch())).rotateZ(Math.toRadians(pose.roll()));
    }

    public static NagaCombat.PartPose pose(Vec3 center, Quaterniond rotation) {
        Vector3d forward = rotation.transform(new Vector3d(0,0,1));
        float yaw = (float)Math.atan2(-forward.x,forward.z);
        float pitch = (float)-Math.atan2(forward.y,Math.hypot(forward.x,forward.z));
        Vector3d up = rotation.transform(new Vector3d(0,1,0));
        new Quaterniond().rotationY(-yaw).rotateX(pitch).invert().transform(up);
        return new NagaCombat.PartPose(center,yaw*Mth.RAD_TO_DEG,pitch*Mth.RAD_TO_DEG,
                (float)Math.atan2(-up.x,up.y)*Mth.RAD_TO_DEG);
    }

    public static NagaCombat.PartPose interpolate(NagaCombat.PartPose a, NagaCombat.PartPose b, double fraction) {
        return pose(a.center().lerp(b.center(),fraction),orientation(a).slerp(orientation(b),fraction));
    }

    /** Render interpolation must not rerun the discrete collision-direction search.
     * Interpolate the already constrained links, then transport each interpolated frame
     * onto its new tangent. This is continuous even at a candidate-search boundary. */
    public static List<NagaCombat.PartPose> interpolateChain(List<NagaCombat.PartPose>a,List<NagaCombat.PartPose>b,double fraction,int count) {
        if(count==0)return List.of();
        List<Vec3> centers=new ArrayList<>(),links=new ArrayList<>();
        centers.add(a.get(0).center().lerp(b.get(0).center(),fraction));
        for(int i=1;i<count;i++){
            Vec3 first=a.get(i).center().subtract(a.get(i-1).center()).normalize();
            Vec3 second=b.get(i).center().subtract(b.get(i-1).center()).normalize();
            Vec3 link=first.lerp(second,fraction).normalize();
            if(link.lengthSqr()<.5)link=first;
            if(i>1)link=limit(links.get(i-2),link,MAX_BEND);
            links.add(link);
            centers.add(centers.get(i-1).add(link.scale(LINK_LENGTH)));
        }
        List<NagaCombat.PartPose> result=new ArrayList<>();
        for(int i=0;i<count;i++){
            Quaterniond q=orientation(a.get(i)).slerp(orientation(b.get(i)),fraction);
            if(i>0){
                Vec3 tangent=links.get(i-1).scale(-1);
                if(i<links.size())tangent=tangent.add(links.get(i).scale(-1)).normalize();
                Vector3d old=q.transform(new Vector3d(0,0,1));
                q=new Quaterniond().rotationTo(old,new Vector3d(tangent.x,tangent.y,tangent.z)).mul(q);
            }
            result.add(pose(centers.get(i),q));
        }
        return List.copyOf(result);
    }

    public static List<NagaCombat.PartPose> solve(List<NagaCombat.PartPose> desired, List<NagaCombat.PartPose> previous) {
        return solve(desired, previous, null);
    }

    /** Grounded chains constrain link placement as well as the input animation points. */
    public static List<NagaCombat.PartPose> solve(List<NagaCombat.PartPose> desired,
                                                 List<NagaCombat.PartPose> previous, double[] minimumY) {
        if(desired.isEmpty())return List.of();
        boolean temporal=previous.size()>=desired.size();
        var head=desired.get(0);
        if(temporal) {
            Vec3 delta=head.center().subtract(previous.get(0).center());
            if(delta.length()>4)delta=delta.normalize().scale(4);
            Quaterniond q=orientation(previous.get(0)),target=orientation(head);
            double angle=2*Math.acos(Math.min(1,Math.abs(q.dot(target))));
            head=pose(previous.get(0).center().add(delta),q.slerp(target,angle>MAX_TURN_PER_TICK?MAX_TURN_PER_TICK/angle:1));
        }
        List<Vec3> centers=new ArrayList<>(),links=new ArrayList<>();
        centers.add(head.center());
        for(int i=1;i<desired.size();i++) {
            Vec3 direction=desired.get(i).center().subtract(centers.get(i-1)).normalize();
            if(direction.lengthSqr()<0.1)direction=i>1?links.get(i-2):new Vec3(0,0,-1);
            if(temporal) {
                Vec3 old=previous.get(i).center().subtract(previous.get(i-1).center()).normalize();
                direction=limit(old,direction,MAX_TURN_PER_TICK);
            }
            if(i>1)direction=limit(links.get(i-2),direction,MAX_BEND);
            direction=separate(centers,links,direction,
                    minimumY == null ? Double.NEGATIVE_INFINITY : minimumY[i],
                    minimumY == null || i + 1 == desired.size() ? Double.NEGATIVE_INFINITY : minimumY[i + 1]);
            links.add(direction);
            centers.add(centers.get(i-1).add(direction.scale(LINK_LENGTH)));
        }
        List<NagaCombat.PartPose> result=new ArrayList<>();
        Vec3 neck=links.isEmpty()?new Vec3(0,0,1):links.get(0).scale(-1);
        Vector3d headForward=orientation(head).transform(new Vector3d(0,0,1));
        Vec3 look=limit(neck,new Vec3(headForward.x,headForward.y,headForward.z),MAX_HEAD_BEND);
        result.add(pose(head.center(),frame(look,orientation(desired.get(0)),
                temporal?orientation(previous.get(0)):null,null)));
        for(int i=1;i<desired.size();i++) {
            Vec3 tangent=links.get(i-1).scale(-1);
            if(i<links.size())tangent=tangent.add(links.get(i).scale(-1)).normalize();
            result.add(pose(centers.get(i),frame(tangent,orientation(desired.get(i)),
                    temporal?orientation(previous.get(i)):null,orientation(result.get(i-1)))));
        }
        if(temporal && maximumStep(previous,result)>Math.toRadians(18)) {
            for(double blend=0.5;blend>=1.0/64;blend*=0.5) {
                List<NagaCombat.PartPose> slower=slowStep(previous,result,blend);
                if(maximumStep(previous,slower)<=Math.toRadians(18) && valid(slower))return List.copyOf(slower);
            }
            Vec3 move=result.get(0).center().subtract(previous.get(0).center());
            return previous.subList(0,result.size()).stream()
                    .map(p->new NagaCombat.PartPose(p.center().add(move),p.yaw(),p.pitch(),p.roll())).toList();
        }
        return List.copyOf(result);
    }


    private static List<NagaCombat.PartPose> slowStep(List<NagaCombat.PartPose> old,List<NagaCombat.PartPose> target,double f) {
        List<Vec3> centers=new ArrayList<>();
        centers.add(target.get(0).center());
        List<Vec3> links=new ArrayList<>();
        for(int i=1;i<target.size();i++) {
            Vec3 a=old.get(i).center().subtract(old.get(i-1).center()).normalize();
            Vec3 b=target.get(i).center().subtract(target.get(i-1).center()).normalize();
            Vec3 direction=limit(a,b,Math.acos(Mth.clamp(a.dot(b),-1,1))*f);
            links.add(direction);
            centers.add(centers.get(i-1).add(direction.scale(LINK_LENGTH)));
        }
        List<NagaCombat.PartPose> result=new ArrayList<>();
        Quaterniond head=orientation(old.get(0)).slerp(orientation(target.get(0)),f);
        result.add(pose(centers.get(0),head));
        for(int i=1;i<centers.size();i++){
            Vec3 tangent=links.get(i-1).scale(-1);
            if(i<links.size())tangent=tangent.add(links.get(i).scale(-1)).normalize();
            result.add(pose(centers.get(i),frame(tangent,orientation(old.get(i)).slerp(orientation(target.get(i)),f),
                    orientation(old.get(i)),orientation(result.get(i-1)))));
        }
        return result;
    }
    static double maximumStep(List<NagaCombat.PartPose> a,List<NagaCombat.PartPose> b) {
        double maximum=0;
        for(int i=0;i<b.size();i++)maximum=Math.max(maximum,2*Math.acos(Math.min(1,Math.abs(orientation(a.get(i)).dot(orientation(b.get(i)))))));
        return maximum;
    }
    static boolean valid(List<NagaCombat.PartPose> parts) {
        for(int i=1;i<parts.size();i++){
            Vec3 link=parts.get(i).center().subtract(parts.get(i-1).center()).normalize();
            if(i>1){
                Vec3 prior=parts.get(i-1).center().subtract(parts.get(i-2).center()).normalize();
                if(prior.dot(link)<Math.cos(MAX_BEND)-1e-8)return false;
            }
            for(int j=0;j<i-1;j++)
                if(parts.get(i).center().distanceTo(parts.get(j).center())<(j==0?HEAD_CLEARANCE:BODY_CLEARANCE)-1e-7)return false;
        }
        if(parts.size()>1) {
            Vec3 neck=parts.get(0).center().subtract(parts.get(1).center()).normalize();
            Vector3d forward=orientation(parts.get(0)).transform(new Vector3d(0,0,1));
            if(neck.dot(new Vec3(forward.x,forward.y,forward.z))<Math.cos(MAX_HEAD_BEND)-1e-7)return false;
        }
        return true;
    }

    /** Parallel transport the dorsal axis, then apply only a bounded twist about the tangent.
     * Comparing Euler roll values directly is invalid when the spine passes through vertical. */
    private static Quaterniond frame(Vec3 tangent,Quaterniond desired,Quaterniond previous,Quaterniond parent) {
        Vector3d forward=new Vector3d(tangent.x,tangent.y,tangent.z).normalize();
        Vector3d goalUp=transport(desired,forward);
        if(parent!=null) {
            Vector3d parentUp=transport(parent,forward);
            // Source roll is a small influence; the connected parent's dorsal frame
            // is the reference. This avoids inconsistent source joint axes twisting a section.
            twist(parentUp,goalUp,forward,Math.toRadians(12));
            goalUp=parentUp;
        }
        Vector3d up=previous==null?new Vector3d(goalUp):transport(previous,forward);
        if(previous!=null)twist(up,goalUp,forward,Math.toRadians(6));
        Vector3d right=new Vector3d(up).cross(forward).normalize();
        up=new Vector3d(forward).cross(right).normalize();
        return new Quaterniond().setFromNormalized(new Matrix3d(right,up,forward)).normalize();
    }

    /** Select a non-intersecting direction on the allowed bend cone. The nearest prior
     * neck pieces already have clearance from the length/bend bound, so skip neighbours. */
    private static Vec3 separate(List<Vec3> centers,List<Vec3> links,Vec3 wanted,double minimumY,double nextMinimumY) {
        if(centers.size()<3 && minimumY==Double.NEGATIVE_INFINITY)return wanted;
        Vec3 base=centers.get(centers.size()-1);
        Vec3 point=base.add(wanted.scale(LINK_LENGTH));
        if(clearance(point,centers)>=0 && floorMargin(point,wanted,minimumY,nextMinimumY)>=0)return wanted;
        Vec3 axis=links.isEmpty()?wanted:links.get(links.size()-1);
        Vec3 side=axis.cross(Math.abs(axis.y)<0.85?new Vec3(0,1,0):new Vec3(1,0,0)).normalize();
        Vec3 up=side.cross(axis).normalize();
        Vec3 best=wanted;
        double bestScore=-Double.MAX_VALUE;
        for(int ring=0;ring<=8;ring++) {
            double angle=MAX_BEND*ring/8;
            int samples=ring==0?1:32;
            for(int j=0;j<samples;j++) {
                double azimuth=Math.PI*2*j/samples;
                Vec3 candidate=axis.scale(Math.cos(angle))
                        .add(side.scale(Math.sin(angle)*Math.cos(azimuth)))
                        .add(up.scale(Math.sin(angle)*Math.sin(azimuth)));
                Vec3 next=base.add(candidate.scale(LINK_LENGTH));
                double margin=Math.min(clearance(next,centers), floorMargin(next,candidate,minimumY,nextMinimumY));
                double score=(margin>=0?1000:margin*100)+candidate.dot(wanted);
                if(score>bestScore){bestScore=score;best=candidate;}
            }
        }
        return best.normalize();
    }
    private static double floorMargin(Vec3 point, Vec3 direction, double minimumY, double nextMinimumY) {
        // A steep downward link needs room to bend before the next section reaches
        // the floor; reacting only after that section intersects is already too late.
        double bestNextPitch = Math.asin(Mth.clamp(direction.y, -1, 1)) + MAX_BEND;
        double unavoidableDrop = LINK_LENGTH * Math.sin(Math.min(0, bestNextPitch));
        return point.y - Math.max(minimumY, nextMinimumY - unavoidableDrop);
    }
    private static double clearance(Vec3 point,List<Vec3> centers) {
        double result=Double.POSITIVE_INFINITY;
        for(int j=0;j<centers.size()-1;j++)
            result=Math.min(result,point.distanceTo(centers.get(j))-(j==0?HEAD_CLEARANCE:BODY_CLEARANCE));
        return result;
    }
    private static Vector3d transport(Quaterniond rotation,Vector3d forward) {
        Vector3d oldForward=rotation.transform(new Vector3d(0,0,1));
        Vector3d up=rotation.transform(new Vector3d(0,1,0));
        new Quaterniond().rotationTo(oldForward,forward).transform(up);
        return up.sub(new Vector3d(forward).mul(up.dot(forward))).normalize();
    }
    private static double signedAngle(Vector3d a,Vector3d b,Vector3d axis) {
        return Math.atan2(new Vector3d(a).cross(b).dot(axis),a.dot(b));
    }
    private static void twist(Vector3d up,Vector3d goal,Vector3d axis,double maximum) {
        new Quaterniond().rotationAxis(Mth.clamp(signedAngle(up,goal,axis),-maximum,maximum),axis.x,axis.y,axis.z).transform(up);
    }

    private static Vec3 limit(Vec3 from,Vec3 to,double maximum) {
        if(from.lengthSqr()<0.1)return to;
        double cosine=Mth.clamp(from.dot(to),-1,1),angle=Math.acos(cosine);
        if(angle<=maximum)return to;
        Vec3 lateral=to.subtract(from.scale(cosine)).normalize();
        if(lateral.lengthSqr()<0.01) lateral=from.cross(Math.abs(from.y)<0.9?new Vec3(0,1,0):new Vec3(1,0,0)).normalize();
        return from.scale(Math.cos(maximum)).add(lateral.scale(Math.sin(maximum))).normalize();
    }
}
