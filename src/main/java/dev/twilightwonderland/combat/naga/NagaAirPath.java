package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * Bounded trajectory search: predict a primary intercept, score incidental bodies, reject
 * blocked/unloaded paths. Optional early steering preserves the flown path and landing.
 */
public final class NagaAirPath {
    private static final double RISE=.31, DROP=.40, TRAIL_STEP=1.0/48;
    private record Steer(double from,double peak,double until,Vec3 offset) {}
    private final Vec3 start,end,forward,side;
    private final double height,bend;
    private final int flightTicks;
    private final List<Steer> steering;
    private Trail trail;

    public NagaAirPath(Vec3 start,Vec3 end,double height,double bend,int flightTicks){
        this(start,end,height,bend,flightTicks,List.of());
    }
    private NagaAirPath(Vec3 start,Vec3 end,double height,double bend,int flightTicks,List<Steer> steering){
        this.start=start;this.end=end;this.height=height;this.bend=bend;this.flightTicks=flightTicks;
        this.steering=List.copyOf(steering);
        forward=end.subtract(start).multiply(1,0,1).normalize();
        side=new Vec3(forward.z,0,-forward.x);
    }
    public Vec3 start(){return start;}
    public Vec3 end(){return end;}
    public double height(){return height;}
    public int flightTicks(){return flightTicks;}

    private static double lift(double t){
        // Break out steeply, drive forward over a shoulder, then pitch down into the soil.
        return Math.sin(Math.PI*.5*Math.min(1,Math.min(t/RISE,(1-t)/DROP)));
    }
    record Quarry(Target motion,AABB box,Vec3 feet,Vec3 eyes,Vec3 guard,boolean carryable) {
        Vec3 offset(double ticks) { return motion.predicted(ticks).subtract(motion.center()); }
        boolean blocks(Vec3 source,Vec3 predictedOffset) {
            return source.subtract(feet.add(predictedOffset)).multiply(1,0,1).dot(guard) > 0;
        }
    }
    record Ambush(NagaAirPath path,int contact,int damage,double score) {}

    public record Target(Vec3 center,Vec3 velocity,double radius,boolean primary) {
        Vec3 predicted(double ticks) {
            Vec3 horizontal=velocity.multiply(1,0,1);
            if(horizontal.lengthSqr()>.55*.55)horizontal=horizontal.normalize().scale(.55);
            double horizon=Math.max(0,Math.min(ticks,48));
            return center.add(horizontal.scale(horizon)).add(0,Math.max(-4,Math.min(4,velocity.y*horizon)),0);
        }
    }
    public Vec3 at(double t) {
        if (t < 0 || t > 1) {
            boolean launching=t<0;
            double u=launching?-t:t-1;
            double ease=.18*-Math.expm1(-u/.18);
            double slope=height*Math.PI*.5/(launching?RISE:DROP);
            double depth=46*u+(slope-46)*ease;
            return (launching?start:end).add(end.subtract(start).multiply(launching?-ease:ease,0,launching?-ease:ease))
                    .add(0,-depth,0);
        }
        Vec3 point=start.lerp(end,t).add(0,(end.y-start.y)*(NagaRig.smooth(t)-t)+height*lift(t),0)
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
    double progress(int age) {
        int elapsed=age-NagaAction.ERUPTION_WARNING;
        if(elapsed<=flightTicks)return elapsed/(double)flightTicks;
        double recovery=NagaAction.AIR_HUNT.duration-NagaAction.ERUPTION_WARNING-flightTicks;
        double fraction=(elapsed-flightTicks)/recovery;
        var trace=trail();
        double landing=trace.distance(1);
        double speed=at(1).distanceTo(at(1-1.0/flightTicks));
        double travel=42*NagaRig.smooth(fraction)+speed*recovery*fraction*(1-fraction)*(1-fraction);
        return trace.parameter(landing+travel,2.1);
    }
    public Vec3 tangent(double t) { return at(t+.002).subtract(at(t-.002)).normalize(); }
    public List<NagaCombat.PartPose> body(double t,int count) {
        var trace=trail();
        double distance=trace.distance(t);
        List<Vec3> points=new ArrayList<>();
        for(int i=0;i<=count;i++)points.add(at(i==0?t:trace.parameter(distance-i*NagaRig.LINK,t)));
        return NagaRig.orient(points,NagaRig.stableLook(tangent(t),forward));
    }
    private Trail trail(){
        if(trail==null)trail=new Trail();
        return trail;
    }

    /** Arc distance is monotone even where the worm doubles back in height. */
    private final class Trail {
        private static final double FIRST=-2;
        private final Vec3[] points=new Vec3[202];
        private final double[] lengths=new double[points.length];
        Trail(){
            for(int i=0;i<points.length;i++){
                points[i]=at(time(i));
                if(i>0)lengths[i]=lengths[i-1]+points[i-1].distanceTo(points[i]);
            }
        }
        private double time(int i){return FIRST+i*TRAIL_STEP;}
        double distance(double t){
            int i=Math.max(0,Math.min(points.length-1,(int)Math.floor((t-FIRST)/TRAIL_STEP)));
            return lengths[i]+points[i].distanceTo(at(t));
        }
        double parameter(double distance,double before){
            int index=Arrays.binarySearch(lengths,distance);
            if(index>=0)return time(index);
            int hi=Math.max(1,Math.min(points.length-1,-index-1)),lo=hi-1;
            double limit=Math.min(before,time(hi)), span=distance(limit)-lengths[lo];
            if(span<1e-8)return time(lo);
            return time(lo)+(limit-time(lo))*Math.max(0,Math.min(1,(distance-lengths[lo])/span));
        }
    }
    private static double heightAt(Vec3 start,Vec3 end,double t,double wanted,double minimum){
        double baseline=start.y+(end.y-start.y)*NagaRig.smooth(t);
        return Math.max(minimum,(wanted-baseline)/lift(t));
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
                Vec3 predicted=primary.predicted(NagaAction.ERUPTION_WARNING+duration*intercept);
                Vec3 startXZ=predicted.subtract(heading.scale(approach));
                Vec3 endXZ=predicted.add(heading.scale(approach*(1-intercept)/intercept));
                double fromY=surface.height(startXZ.x,startXZ.z),toY=surface.height(endXZ.x,endXZ.z);
                if(!Double.isFinite(fromY)||!Double.isFinite(toY))continue;
                Vec3 start=new Vec3(startXZ.x,fromY+1.5,startXZ.z),end=new Vec3(endXZ.x,toY+1.5,endXZ.z);
                if(start.subtract(boss).horizontalDistance()>40)continue;
                double height=heightAt(start,end,intercept,predicted.y+clearance,7);
                if(height>48)continue;
                NagaAirPath path=new NagaAirPath(start,end,height,bend,duration);
                boolean valid=true;
                for(int i=0;i<=64;i++){if(!clear.test(path.at(i/64.0))){valid=false;break;}}
                if(!valid)continue;
                double score=0;boolean interceptsPrimary=false;
                for(Target target:targets){
                    double closest=Double.MAX_VALUE;
                    for(int i=2;i<=duration;i++){
                        Vec3 point=target.predicted(NagaAction.ERUPTION_WARNING+i);
                        Vec3 mouth=path.mouth(i/(double)duration);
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
    static List<Ambush> ambushes(Vec3 boss,Quarry primary,List<Quarry> neighbors,NagaRig.Surface surface,
                                  BiPredicate<Vec3,Vec3> visible,boolean lowArc) {
        Vec3 direction=primary.motion().center().subtract(boss).multiply(1,0,1).normalize();
        if(direction.lengthSqr()<.5)direction=new Vec3(0,0,1);
        var candidates=new ArrayList<Ambush>();
        int warning=NagaAction.ERUPTION_WARNING;
        for(float angle:new float[]{0,-40,40,-85,85,-135,135,180})
            for(int ticks:new int[]{38,50})
                for(double approach:lowArc?new double[]{3.5,6,9}:new double[]{8,12})
                    for(double reach:lowArc?new double[]{3.6,7,13}:new double[]{11,17}){
                        Vec3 heading=NagaRig.rotate(direction,angle);
                        double crossing=approach/(approach+reach);
                        Vec3 predicted=primary.motion().predicted(warning+ticks*(crossing-(lowArc?.07:0)));
                        if(lowArc&&!primary.carryable()&&reach<5)
                            predicted=predicted.lerp(primary.motion().predicted(warning+ticks),.65);
                        Vec3 a=predicted.subtract(heading.scale(approach)),b=predicted.add(heading.scale(reach));
                        if(a.subtract(boss).horizontalDistance()>40||b.subtract(boss).horizontalDistance()>48)continue;
                        double floor=surface.height(a.x,a.z),landing=surface.height(b.x,b.z);
                        if(!Double.isFinite(floor)||!Double.isFinite(landing))continue;
                        Vec3 from=new Vec3(a.x,floor+1.5,a.z),to=new Vec3(b.x,landing+1.5,b.z);
                        double height=lowArc?Math.max(1.10,Math.abs(floor-landing)*.7)
                                :heightAt(from,to,crossing,predicted.y+.8,7);
                        if(height>(lowArc?3.5:45))continue;
                        var path=new NagaAirPath(from,to,height,angle<0?-1.1:1.1,ticks);
                        Ambush attempt=estimate(path,primary,visible);
                        if(attempt.damage()==0)continue;
                        double score=attempt.score()-.09*from.subtract(boss).horizontalDistance()-.04*height;
                        for(var other:neighbors)score+=estimate(path,other,visible).damage()*.10;
                        candidates.add(new Ambush(path,attempt.contact(),attempt.damage(),score));
                    }
        candidates.sort(Comparator.comparingDouble(Ambush::score).reversed());
        return candidates;
    }

    static Ambush estimate(NagaAirPath path,Quarry target,BiPredicate<Vec3,Vec3> visible) {
        int warning=NagaAction.ERUPTION_WARNING, flight=path.flightTicks(), contact=-1;
        Vec3 from=path.mouth(-1.0/flight);
        for(int tick=0;tick<flight;tick++){
            Vec3 to=path.mouth(tick/(double)flight);
            Vec3 offset=target.offset(warning+tick);
            var box=target.box().move(offset);
            if(sweptMouth(from,to,box)&&visible.test(closest(from,to,box.getCenter()),target.eyes().add(offset))){
                if(target.blocks(from,offset))return new Ambush(path,-1,0,0);
                contact=tick;
                break;
            }
            from=to;
        }
        if(contact>=0&&target.carryable()){
            int hold=(flight-contact-1)/NagaAirAttack.HOLD_INTERVAL;
            int damage=(int)(NagaAirAttack.CAPTURE_DAMAGE+hold*NagaAirAttack.HOLD_DAMAGE+NagaAction.AIR_HUNT.damage);
            return new Ambush(path,contact,damage,damage-contact*.12);
        }
        Vec3 offset=target.offset(warning+flight),feet=target.feet().add(offset);
        boolean impact=(contact<0||flight-contact>=10)&&feet.distanceToSqr(path.end())<25
                &&Math.abs(feet.y-path.end().y)<=2.5&&!target.blocks(path.end(),offset)
                &&visible.test(path.end(),target.eyes().add(offset));
        int damage=(int)((contact>=0?NagaAirAttack.CAPTURE_DAMAGE:0)+(impact?NagaAction.AIR_HUNT.damage:0));
        return new Ambush(path,contact,damage,damage-(contact<0?3:contact*.12));
    }

    Vec3 mouth(double t) { return at(t).add(NagaRig.stableLook(tangent(t),forward).scale(1.8)); }
    static Vec3 closest(Vec3 a,Vec3 b,Vec3 point){
        Vec3 d=b.subtract(a);double t=d.lengthSqr()<1e-8?0:Math.max(0,Math.min(1,point.subtract(a).dot(d)/d.lengthSqr()));
        return a.add(d.scale(t));
    }
    public static boolean sweptMouth(Vec3 from,Vec3 to,AABB victim) {
        return victim.inflate(1.65).contains(from)||victim.inflate(1.65).clip(from,to).isPresent();
    }
}
