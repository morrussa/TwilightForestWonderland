package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.function.Predicate;

/**
 * Bounded trajectory search: predict a primary intercept, score incidental bodies, reject
 * blocked/unloaded paths. Optional early steering preserves the flown path and landing.
 */
public record NagaAirPath(Vec3 start,Vec3 end,double height,double bend,int flightTicks,List<Steer> steering) {
    record Steer(double from,double peak,double until,Vec3 offset) {}
    public NagaAirPath {
        steering=List.copyOf(steering);
    }
    public NagaAirPath(Vec3 start,Vec3 end,double height,double bend,int flightTicks){
        this(start,end,height,bend,flightTicks,List.of());
    }
    public record Target(Vec3 center,Vec3 velocity,double radius,boolean primary) {
        Vec3 predicted(double ticks) {
            Vec3 horizontal=velocity.multiply(1,0,1);
            if(horizontal.lengthSqr()>.55*.55)horizontal=horizontal.normalize().scale(.55);
            double horizon=Math.max(0,Math.min(ticks,48));
            return center.add(horizontal.scale(horizon)).add(0,Math.max(-4,Math.min(4,velocity.y*horizon)),0);
        }
    }
    public Vec3 at(double t) {
        Vec3 direction=end.subtract(start).multiply(1,0,1).normalize();
        if(t<0)return start.add(direction.scale(t*8)).add(0,t*48,0);
        // The landing was checked inside the arena. Sink there rather than running ten
        // more blocks out of bounds underground and losing the combat target.
        if(t>1)return end.add(direction.scale(2*(1-Math.exp(-4*(t-1))))).add(0,-(t-1)*48,0);
        Vec3 side=new Vec3(direction.z,0,-direction.x);
        Vec3 point=start.lerp(end,t).add(0,4*height*t*(1-t),0)
                .add(side.scale(bend*Math.sin(2*Math.PI*t)*Math.sin(Math.PI*t)));
        for(var turn:steering)if(t>turn.from&&t<turn.until){
            double f=t<turn.peak?(t-turn.from)/(turn.peak-turn.from):(turn.until-t)/(turn.until-turn.peak);
            point=point.add(turn.offset.scale(NagaRig.smooth(f)));
        }
        return point;
    }
    NagaAirPath steer(double t, Target target) {
        if(t<.07||t>.27||steering.size()>=3)return this;
        double peak=.45;
        Vec3 predicted=target.predicted((peak-t)*flightTicks);
        Vec3 error=predicted.subtract(at(peak).add(tangent(peak).scale(1.8))).multiply(1,.35,1);
        if(error.lengthSqr()<.45*.45||error.lengthSqr()>7*7)return this;
        Vec3 correction=error.scale(Math.min(.62,.85/error.length()));
        var adjusted=new ArrayList<>(steering);
        adjusted.add(new Steer(t,peak,.78,correction));
        return new NagaAirPath(start,end,height,bend,flightTicks,adjusted);
    }
    public Vec3 tangent(double t) { return at(t+.002).subtract(at(t-.002)).normalize(); }
    public List<NagaCombat.PartPose> body(double t,int count) {
        List<Vec3> points=new ArrayList<>();Vec3 head=at(t);points.add(head);
        double cursor=t;
        for(int i=1;i<=count;i++){
            Vec3 previous=points.get(i-1),next=previous;
            for(int step=0;step<100;step++){
                cursor-=.003;next=at(cursor);
                if(next.distanceTo(previous)>=3)break;
            }
            Vec3 direction=next.subtract(previous).normalize();
            points.add(previous.add(direction.scale(3)));
        }
        return NagaRig.orient(points,tangent(t));
    }
    public static Optional<NagaAirPath> select(Vec3 boss,List<Target> targets,NagaRig.Surface surface,
                                               Predicate<Vec3> clear,double seed) {
        return select(boss,targets,surface,clear,seed,path->true);
    }
    public static Optional<NagaAirPath> select(Vec3 boss,List<Target> targets,NagaRig.Surface surface,
                                               Predicate<Vec3> clear,double seed,Predicate<NagaAirPath> recoveryFits) {
        Target primary=targets.stream().filter(Target::primary).findFirst().orElse(null);
        if(primary==null)return Optional.empty();
        Vec3 direction=primary.center.subtract(boss).multiply(1,0,1).normalize();
        if(direction.lengthSqr()<.5)direction=new Vec3(0,0,1);
        NagaAirPath best=null;double bestScore=-Double.MAX_VALUE;
        for(double angle:new double[]{0,-35,35,-70,70,140,-140})for(int duration:new int[]{44,52})
            for(double bend:new double[]{-2.4,2.4})for(double approach:new double[]{8,12,16})
                for(double clearance:new double[]{.2,1.7,3.0}){
                Vec3 heading=NagaRig.rotate(direction,(float)angle);
                double intercept=.44;
                Vec3 predicted=primary.predicted(18+duration*intercept);
                Vec3 startXZ=predicted.subtract(heading.scale(approach));
                Vec3 endXZ=predicted.add(heading.scale(approach*(1-intercept)/intercept));
                double fromY=surface.height(startXZ.x,startXZ.z),toY=surface.height(endXZ.x,endXZ.z);
                if(!Double.isFinite(fromY)||!Double.isFinite(toY))continue;
                Vec3 start=new Vec3(startXZ.x,fromY+1.5,startXZ.z),end=new Vec3(endXZ.x,toY+1.5,endXZ.z);
                if(start.subtract(boss).horizontalDistance()>40)continue;
                double baseline=start.y+(end.y-start.y)*intercept;
                double height=Math.max(7,(predicted.y-baseline+clearance)/(4*intercept*(1-intercept)));
                if(height>48)continue;
                NagaAirPath path=new NagaAirPath(start,end,height,bend,duration);
                boolean valid=true;
                for(int i=0;i<=64;i++){if(!clear.test(path.at(i/64.0))){valid=false;break;}}
                if(!valid)continue;
                double score=0;boolean interceptsPrimary=false;
                for(Target target:targets){
                    double closest=Double.MAX_VALUE;
                    for(int i=2;i<=duration;i++){
                        Vec3 point=target.predicted(18+i);
                        double t=i/(double)duration;
                        Vec3 mouth=path.at(t).add(path.tangent(t).scale(1.8));
                        closest=Math.min(closest,mouth.distanceTo(point));
                    }
                    if(target.primary)interceptsPrimary=closest<1.65+Math.min(.9,target.radius);
                    if(target.primary)score+=25-Math.min(30,closest*5);
                    if(closest<target.radius+2.0)score+=target.primary?20:8;
                }
                if(!interceptsPrimary)continue;
                score-=start.distanceTo(boss)*.08+height*.04;
                score+=Math.sin(seed+angle*.1+bend)*.08;
                if(score>bestScore&&recoveryFits.test(path)){bestScore=score;best=path;}
            }
        return Optional.ofNullable(best);
    }
    public static boolean sweptMouth(Vec3 from,Vec3 to,AABB victim) {
        return victim.inflate(1.65).contains(from)||victim.inflate(1.65).clip(from,to).isPresent();
    }
}
