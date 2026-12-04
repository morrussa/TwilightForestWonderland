package dev.twilightwonderland.combat.naga;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** A committed leap: continuous take-off/apex tangents and an accelerating descent. */
public final class NagaBurrow {
    public static final int LOCK = 48, LAUNCH = 68, PEAK = 102, LAND = 130;
    public static final int EMERGE = 168, RECOVER = 248, SETTLE = 20, END = RECOVER + SETTLE;
    public static final double HEAD_HEIGHT = 3;
    public record Plan(Vec3 origin, Vec3 target, Vec3 landing, NagaAction action, float entryYaw) {
        public Plan(Vec3 origin, Vec3 target, Vec3 landing, NagaAction action) {
            this(origin, target, landing, action, 0);
        }
        public Vec3 forward() {
            Vec3 delta = target.subtract(origin).multiply(1, 0, 1);
            return delta.horizontalDistanceSqr() < 1 ? new Vec3(-Mth.sin(entryYaw * Mth.DEG_TO_RAD), 0,
                    Mth.cos(entryYaw * Mth.DEG_TO_RAD)) : delta.normalize();
        }
        public float yaw() {
            Vec3 d=forward();
            return (float)Math.toDegrees(Math.atan2(-d.x,d.z));
        }
        public Vec3 anchor(double tick) {
            return head(Math.min(tick,LAND)).add(0,-HEAD_HEIGHT,0);
        }
        public Vec3 head(double tick) {
            Vec3 start=origin.add(0,HEAD_HEIGHT,0),apex=target.add(0,0.5,0),end=landing.add(0,HEAD_HEIGHT,0);
            Vec3 forward=forward(),side=new Vec3(-forward.z,0,forward.x);
            double rise=PEAK-LAUNCH,fall=LAND-PEAK;
            double speed=Math.max(.32,target.subtract(origin).horizontalDistance()/rise*.8);
            Vec3 crest=forward.scale(speed);
            if(tick>LAND) {
                double time=tick-LAND;
                Vec3 impact=end.subtract(apex).multiply(1,2,1).scale(1/fall);
                double initial=Math.max(.1,-impact.y),terminal=2.4;
                double accelerating=Math.min(time,Math.max(0,(terminal-initial)/.12));
                double depth=initial*accelerating+.06*accelerating*accelerating
                        +Math.max(initial,terminal)*(time-accelerating);
                // Keep going into the impact shaft. Each section passes through the same point.
                return end.add(impact.multiply(1,0,1).scale(7*(1-Math.exp(-time/7)))).add(0,-depth,0);
            }
            if(tick<=PEAK) {
                double t=Mth.clamp((tick-LAUNCH)/rise,0,1);
                Vec3 launch=forward.scale(Math.max(.4,speed)).add(0,2*(apex.y-start.y)/rise,0);
                Vec3 point=hermite(start,apex,launch.scale(rise),crest.scale(rise),t);
                // A curved neck leaves the shaft before the rear body, including near-vertical attacks.
                double bow=Math.max(action==NagaAction.BURROW_TURN?3:1.5,
                        8-target.subtract(origin).horizontalDistance()*.5);
                return point.add(side.scale(bow*Math.pow(Math.sin(Math.PI*t),2)));
            }
            double t=Mth.clamp((tick-PEAK)/fall,0,1);
            Vec3 impact=end.subtract(apex).multiply(1,2,1).scale(1/fall);
            return hermite(apex,end,crest.scale(fall),impact.scale(fall),t);
        }
        public Vec3 direction(double tick) {
            return head(tick+.05).subtract(head(Math.max(LAUNCH,tick-.05))).normalize();
        }
        public float roll(double tick) {
            return action==NagaAction.BURROW_TURN
                    ?(float)(25*Math.sin(Math.PI*Mth.clamp((tick-LAUNCH)/(LAND-LAUNCH),0,1))):0;
        }
        public List<NagaCombat.PartPose> poses(double tick,int count) {
            tick=Mth.clamp(tick,LAUNCH,EMERGE);
            List<Vec3> trail=new ArrayList<>();
            for(double t=tick;t>LAUNCH;t-=.5)trail.add(head(t));
            trail.add(head(LAUNCH));
            Vec3 forward=forward(),side=new Vec3(-forward.z,0,forward.x);
            Vec3 tangent=direction(LAUNCH);
            // Extend the actual launch tangent into a curved underground backbone, never a vertical rod.
            for(double s=1;s<=(count+3)*NagaPoseSolver.LINK_LENGTH;s+=.5)
                trail.add(head(LAUNCH).subtract(tangent.multiply(12*Math.tanh(s/12),s,12*Math.tanh(s/12)))
                        .add(side.scale(3*(1-Math.cos(s*.12))))
                        .subtract(forward.scale(2*(1-Math.cos(s*.09)))));
            return follow(head(tick),direction(tick),roll(tick),trail,count);
        }
        public double jaw(double tick,boolean holding) {
            if(tick<LAUNCH)return 5;
            if(holding)return 22;
            return tick<PEAK+4?42:8+34*(1-smooth(Mth.clamp((tick-PEAK-4)/12,0,1)));
        }
    }
    public static List<NagaCombat.PartPose> follow(Vec3 head,Vec3 direction,float roll,List<Vec3> trail,int count) {
        List<NagaCombat.PartPose> result=new ArrayList<>();
        result.add(oriented(head,direction,roll));
        for(int i=1;i<=count;i++){
            Vec3 point=trailPoint(trail,i*NagaPoseSolver.LINK_LENGTH);
            result.add(oriented(point,result.get(i-1).center().subtract(point),(float)(roll*Math.exp(-i*.12))));
        }
        return result;
    }
    private static Vec3 hermite(Vec3 a,Vec3 b,Vec3 startVelocity,Vec3 endVelocity,double t) {
        double t2=t*t,t3=t2*t;
        return a.scale(2*t3-3*t2+1).add(b.scale(-2*t3+3*t2))
                .add(startVelocity.scale(t3-2*t2+t)).add(endVelocity.scale(t3-t2));
    }
    private static Vec3 trailPoint(List<Vec3> trail,double length) {
        for(int i=1;i<trail.size();i++){
            double span=trail.get(i-1).distanceTo(trail.get(i));
            if(length<=span)return trail.get(i-1).lerp(trail.get(i),span<1e-6?0:length/span);
            length-=span;
        }
        return trail.get(trail.size()-1);
    }
    public static NagaCombat.PartPose oriented(Vec3 point,Vec3 forward,float roll) {
        return new NagaCombat.PartPose(point,(float)Math.toDegrees(Math.atan2(-forward.x,forward.z)),
                (float)-Math.toDegrees(Math.atan2(forward.y,forward.horizontalDistance())),roll);
    }
    private NagaBurrow() {}
    public static double reachHeight(int count) {
        double highest = 0;
        for (NagaAction action : new NagaAction[]{NagaAction.IDLE, NagaAction.BITE})
            for (int tick = 0; tick <= action.duration; tick++)
                highest = Math.max(highest, NagaMotions.sample(action, tick / (double) action.duration, count).points()[0].y);
        return highest + 0.72 * NagaDimensions.SCALE;
    }
    public static NagaAction choose(double horizontalDistance, int attempt) {
        return attempt % 2 == 0 ? NagaAction.BURROW_DIAGONAL : NagaAction.BURROW_TURN;
    }
    static double smooth(double t) { return t * t * (3 - 2 * t); }
}
