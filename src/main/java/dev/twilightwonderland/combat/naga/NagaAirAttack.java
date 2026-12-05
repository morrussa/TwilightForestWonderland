package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import twilightforest.entity.boss.Naga;
import java.util.*;

/** Transient capture ownership. Every exit releases passengers; no persistent player flags. */
public final class NagaAirAttack {
    public static final float CAPTURE_DAMAGE=10, HOLD_DAMAGE=2;
    public static final int HOLD_INTERVAL=10;
    private static final ResourceKey<DamageType> GRAB_DAMAGE=ResourceKey.create(Registries.DAMAGE_TYPE,
            new ResourceLocation(TwilightWonderland.MOD_ID,"naga_grab"));
    private final Naga naga;
    private final NagaCombat combat;
    /** Next pressure tick, relative to this action's clock, for each successful capture. */
    private final Map<UUID,Integer> captured=new LinkedHashMap<>();
    private final Set<UUID> touched=new HashSet<>();
    private NagaAirPath path;
    private boolean countered,releasing,slam,oldGravity,oldPhysics,ownsPhysics;
    private double groundY;
    private NagaEmergence arrival,departure,exit;
    private Vec3 lastRelocation;
    private UUID tracked;
    private Vec3 lastTargetPosition, velocity=Vec3.ZERO;
    private long trackedAt=Long.MIN_VALUE;
    private int samples,steers;
    private String planStatus = "";
    public NagaAirAttack(Naga naga,NagaCombat combat){this.naga=naga;this.combat=combat;}
    public NagaAirPath path(){return path;}
    public boolean countered(){return countered;}
    public int capturedCount(){return captured.size();}
    public boolean releasing(){return releasing;}
    public double groundY(){return groundY;}
    NagaEmergence exit(){return exit;}
    public int steeringCount(){return steers;}
    public String planStatus(){return planStatus;}
    public void track(LivingEntity target) {
        long now=naga.level().getGameTime();
        Vec3 position=target.position();
        if(!target.getUUID().equals(tracked)||now-trackedAt>3){
            tracked=target.getUUID();lastTargetPosition=position;trackedAt=now;samples=0;velocity=Vec3.ZERO;
            return;
        }
        if(now<=trackedAt)return;
        Vec3 measured=position.subtract(lastTargetPosition).scale(1.0/(now-trackedAt));
        lastTargetPosition=position;trackedAt=now;
        if(measured.lengthSqr()>2.25){samples=0;velocity=Vec3.ZERO;return;}
        velocity=velocity.lerp(measured,.36);
        samples=Math.min(8,samples+1);
    }
    Vec3 predictedOffset(LivingEntity target, double ticks) {
        Vec3 movement = samples >= 3 && target.getUUID().equals(tracked)
                ? velocity : target.getDeltaMovement();
        if (target.onGround()) movement = movement.multiply(1, 0, 1);
        var forecast = new NagaAirPath.Target(Vec3.ZERO, movement, 0, true);
        return forecast.predicted(ticks);
    }
    private NagaAirPath.Target intercept(LivingEntity target,boolean primary){
        Vec3 movement=primary&&samples>=3&&target.getUUID().equals(tracked)?velocity:target.getDeltaMovement();
        if(target.onGround())movement=movement.multiply(1,0,1);
        return new NagaAirPath.Target(target.getBoundingBox().getCenter(),movement,Math.max(.5,target.getBbWidth()/2),primary);
    }
    public boolean prepareRelocation(LivingEntity target){
        record Landing(Vec3 head,Vec3 root,float yaw,double score,List<NagaCombat.PartPose> pose,NagaRig.Surface surface){}
        List<Landing> candidates=new ArrayList<>();
        var source=NagaSourceMotion.idle(0).points().get(0).multiply(1,0,1);
        for(double distance:new double[]{3.5,5.5,8,12,16})for(int side=0;side<16;side++){
            float heading=side*22.5F;Vec3 direction=NagaRig.forward(heading);
            Vec3 head=target.position().subtract(direction.scale(distance));
            double floor=NagaTerrain.floor(naga,head.x,head.z,naga.getY());
            if(!Double.isFinite(floor)||!withinArena(head)||head.subtract(naga.position()).horizontalDistance()>42)continue;
            Vec3 root=new Vec3(head.x,floor,head.z).subtract(NagaRig.rotate(source,heading));
            var surface=NagaTerrain.surface(naga,floor);
            var idle=NagaRig.idle(root,heading,combat.count(),0,surface);
            if(!NagaTerrain.clear(naga,idle,true,surface)){
                var narrow=NagaEmergence.plan(naga,root,heading,floor,combat.count(),false);
                if(narrow==null)continue;
                idle=narrow.settled();
            }
            double score=distance+head.distanceTo(naga.position())*.12+Math.abs(floor-target.getY())*.75;
            if(!combat.visible(idle.get(0).center(),target))score+=10;
            if(lastRelocation!=null&&head.distanceToSqr(lastRelocation)<16)score+=20;
            candidates.add(new Landing(new Vec3(head.x,floor+1.5,head.z),root,heading,score,idle,surface));
        }
        candidates.sort(Comparator.comparingDouble(Landing::score));
        Landing chosen=null;
        for(var candidate:candidates.stream().limit(24).toList()){
            if(!combat.visible(candidate.pose.get(0).center(),target))continue;
            var before=candidate.pose;boolean safe=true,reaches=false;
            for(int tick=1;tick<=NagaAction.BITE.duration;tick++){
                var next=NagaRig.stanceAction(candidate.pose,NagaAction.BITE,tick,candidate.yaw,candidate.surface,target.getBoundingBox().getCenter());
                if(!NagaTerrain.step(naga,before,next,6,candidate.surface)){safe=false;break;}
                if(NagaAction.BITE.active(tick)&&NagaCombat.bounds(NagaDimensions.box(next.get(0),0,true)).intersects(target.getBoundingBox()))reaches=true;
                before=next;
            }
            if(safe&&reaches){chosen=candidate;break;}
        }
        if(chosen!=null&&setRelocation(chosen.head,chosen.root,chosen.yaw))return true;
        for(var candidate:candidates.stream().limit(12).toList())
            if(candidate!=chosen&&setRelocation(candidate.head,candidate.root,candidate.yaw))return true;
        return false;
    }
    private boolean setRelocation(Vec3 head,Vec3 root,float yaw) {
        var planned=NagaEmergence.plan(naga,root,yaw,root.y,combat.count(),true);
        if(planned==null)return false;
        path=new NagaAirPath(naga.position().add(0,1.5,0),head,7,0,44);
        arrival=planned;lastRelocation=head;groundY=naga.getY();
        return true;
    }
    public boolean prepare(LivingEntity target) {
        double floor=naga.getY();
        List<NagaAirPath.Target> targets=naga.level().getEntitiesOfClass(LivingEntity.class,naga.getBoundingBox().inflate(48,64,48))
                .stream().filter(combat::validTarget).map(e->intercept(e,e==target)).toList();
        NagaEmergence[] recovery={null};
        int[] checks={0,0,0,0};
        Map<Long,Double> heights=new HashMap<>();
        NagaRig.Surface terrain=(x,z)->heights.computeIfAbsent(((long)Math.floor(x*4)<<32)^((long)Math.floor(z*4)&0xffffffffL),
                key->NagaTerrain.floor(naga,x,z,floor));
        var found=NagaAirPath.select(naga.position(),targets,terrain,
                p->{checks[0]++;boolean clear=clearFlightHead(p);if(!clear)checks[1]++;return clear;},0,candidate->{
                    checks[2]++;
                    var plan=supportedRecovery(candidate,target);
                    if(plan==null){checks[3]++;return false;}
                    recovery[0]=plan;
                    return true;
                });
        planStatus="headChecks="+checks[0]+" blocked="+checks[1]+" recoveries="+checks[2]+" rejected="+checks[3];
        if(found.isEmpty())return false;
        path=found.get();groundY=floor;
        var planned=recovery[0];
        var nativeExit=NagaEmergence.plan(naga,planned.root(),planned.yaw(),planned.floor(),combat.count(),true);
        arrival=nativeExit!=null?nativeExit:planned;
        return true;
    }
    private NagaEmergence supportedRecovery(NagaAirPath candidate,LivingEntity target){
        var head=candidate.end();
        double floor=head.y-1.5;
        Vec3 towards=target.position().subtract(head);
        float preferred=(float)Math.toDegrees(Math.atan2(-towards.x,towards.z));
        var neutral=NagaSourceMotion.idle(0).points().get(0).multiply(1,0,1);
        for(float heading:new float[]{preferred,preferred-60,preferred+60,combat.facing(),preferred+180}){
            Vec3 root=new Vec3(head.x,floor,head.z).subtract(NagaRig.rotate(neutral,heading));
            var planned=NagaEmergence.plan(naga,root,heading,floor,combat.count(),false);
            if(planned!=null)return planned;
        }
        return null;
    }
    private boolean withinArena(Vec3 p) {
        if(!naga.isRestrictionPointValid(naga.level().dimension()))return true;
        var home=naga.getRestrictionPoint().pos();
        return Math.abs(p.x-home.getX())<=42&&Math.abs(p.z-home.getZ())<=42&&p.y<=home.getY()+64;
    }
    public void begin() {
        release(false);touched.clear();countered=false;slam=false;
        departure=new NagaEmergence(combat.anchor(),combat.facing(),naga.getY(),combat.poses(),false);
        exit=null;steers=0;
        if(!ownsPhysics){oldGravity=naga.isNoGravity();oldPhysics=naga.noPhysics;ownsPhysics=true;}
        naga.setDeltaMovement(Vec3.ZERO);naga.setNoGravity(true);naga.noPhysics=true;
    }
    void emerge(boolean land){
        // A captured victim may now be on the ground beside the landing, not on the
        // original high perch. Face its released position without changing the flown path.
        if(land&&combat.action()==NagaAction.AIR_HUNT&&combat.validTarget(naga.getTarget())){
            var refreshed=supportedRecovery(path,naga.getTarget());
            if(refreshed!=null)arrival=refreshed;
        }
        exit=land&&arrival!=null?arrival:departure;
        groundY=exit.floor();
    }
    boolean returnToDeparture(){
        if(exit==departure)return false;
        emerge(false);
        return true;
    }
    private boolean clearFlightHead(Vec3 point){
        return withinArena(point)&&naga.level().hasChunkAt(BlockPos.containing(point))
                &&!naga.level().getBlockCollisions(naga,new AABB(point.x-1.35,point.y-.8,point.z-1.35,
                point.x+1.35,point.y+1.2,point.z+1.35)).iterator().hasNext();
    }
    NagaAirPath steer(int age) {
        int t=age-18;
        if(t<4||t%4!=0||countered||!captured.isEmpty()||samples<3||path==null
                ||naga.level().getGameTime()-trackedAt>2)return path;
        var target=naga.getTarget();
        if(!combat.validTarget(target)||!target.getUUID().equals(tracked))return path;
        double phase=t/(double)path.flightTicks();
        var candidate=path.steer(phase,intercept(target,true));
        if(candidate==path)return path;
        for(double q=phase;q<.80;q+=.025)if(!clearFlightHead(candidate.at(q)))return path;
        // Check the clipping-relevant part of the spine as the changed path passes down it.
        double soil=Math.min(path.start().y,path.end().y)-1.5;
        var previous=candidate.body(phase,combat.count());
        for(double q=phase+.06;q<1.02;q+=.06){
            var next=candidate.body(q,combat.count());
            if(!NagaTerrain.exitStep(naga,previous,next,soil))return path;
            previous=next;
        }
        path=candidate;steers++;
        return path;
    }
    public boolean isCaptured(Entity entity) {
        return captured.containsKey(entity.getUUID())||naga.level().isClientSide&&entity.getVehicle()==naga
                &&combat.action()==NagaAction.AIR_HUNT;
    }
    public boolean canCarry(Entity entity) {
        return combat.action()==NagaAction.AIR_HUNT&&!countered&&entity instanceof LivingEntity living
                &&combat.validTarget(living)&&entity.getBbWidth()<=2.8&&entity.getBbHeight()<=4&&captured.size()<3;
    }
    public Vec3 seat(Entity entity) {
        var pose=combat.poses().get(0);
        Vec3 forward=NagaRig.forward(pose.yaw()).scale(Math.cos(Math.toRadians(pose.pitch())))
                .add(0,-Math.sin(Math.toRadians(pose.pitch())),0);
        int index=Math.max(0,naga.getPassengers().indexOf(entity));
        Vec3 sideways=NagaRig.forward(pose.yaw()+90).scale((index%3-1)*.45);
        return NagaRoar.mouth(pose).add(forward.scale(-.35)).add(sideways).add(0,-entity.getBbHeight()*.45,0);
    }
    public void tick(int age,List<NagaCombat.PartPose> previous,List<NagaCombat.PartPose> poses) {
        if(!(naga.level() instanceof ServerLevel level)||path==null)return;
        int landing=18+path.flightTicks();
        if(age<=18&&age%3==0){
            Vec3 p=path.start();
            level.sendParticles(ParticleTypes.CLOUD,p.x,p.y-1.3,p.z,18,1.8,.1,1.8,.04);
            if(age==3)naga.playSound(SoundEvents.WARDEN_DIG,2,.75F);
        }
        if(age==18)naga.playSound(SoundEvents.GENERIC_EXPLODE,2,.75F);
        captured.keySet().removeIf(id->!(level.getEntity(id) instanceof LivingEntity e)||!e.isAlive()||e.level()!=level);
        for(UUID id:List.copyOf(captured.keySet())){
            if(level.getEntity(id) instanceof LivingEntity victim){
                if(victim.getVehicle()!=naga){captured.remove(id);continue;}
                if(!combat.validTarget(victim)){release(true);break;}
                if(combat.block(victim,poses.get(0).center())){counter();break;}
                victim.fallDistance=0;
            }
        }
        // Resolve every guard before any pressure on this tick. Landing owns its own tick.
        if(!countered&&age<landing)for(UUID id:List.copyOf(captured.keySet())){
            Integer nextDamage=captured.get(id);
            if(nextDamage!=null&&age>=nextDamage&&level.getEntity(id) instanceof LivingEntity victim
                    &&victim.isAlive()&&victim.getVehicle()==naga){
                captured.put(id,age+HOLD_INTERVAL);
                capturedDamage(victim,poses.get(0).center(),HOLD_DAMAGE);
            }
        }
        if(!countered&&age>=18&&age<landing&&!previous.isEmpty()){
            Vec3 from=NagaRoar.mouth(previous.get(0)),to=NagaRoar.mouth(poses.get(0));
            AABB area=new AABB(from,to).inflate(2.5);
            var candidates=level.getEntitiesOfClass(LivingEntity.class,area).stream()
                    .filter(combat::validTarget).filter(v->!touched.contains(v.getUUID()))
                    .sorted(Comparator.comparingDouble(v->v.position().distanceToSqr(from))).toList();
            for(var victim:candidates){
                if(!NagaAirPath.sweptMouth(from,to,victim.getBoundingBox()))continue;
                Vec3 closest=closest(from,to,victim.getBoundingBox().getCenter());
                if(level.clip(new ClipContext(closest,victim.getEyePosition(),ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE,naga)).getType()!=HitResult.Type.MISS)continue;
                touched.add(victim.getUUID());
                if(combat.block(victim,from)){counter();break;}
                if(!canCarry(victim)){damage(victim,from,CAPTURE_DAMAGE);continue;}
                if(victim.isPassenger())victim.stopRiding();
                if(victim.startRiding(naga,true)){
                    captured.put(victim.getUUID(),age+HOLD_INTERVAL);victim.fallDistance=0;
                    capturedDamage(victim,from,CAPTURE_DAMAGE);
                }
            }
        }
        if(age>=landing&&!slam){slam=true;impact();}
    }
    private static Vec3 closest(Vec3 a,Vec3 b,Vec3 point){
        Vec3 d=b.subtract(a);double t=d.lengthSqr()<1e-8?0:Math.max(0,Math.min(1,point.subtract(a).dot(d)/d.lengthSqr()));
        return a.add(d.scale(t));
    }
    public void counter() {
        if(countered)return;
        countered=true;
        naga.playSound(SoundEvents.SHIELD_BLOCK,2,.65F);
        if(naga.level() instanceof ServerLevel level){
            Vec3 mouth=NagaRoar.mouth(combat.poses().get(0));
            level.sendParticles(ParticleTypes.CRIT,mouth.x,mouth.y,mouth.z,24,1,1,1,.2);
        }
        release(true);
    }
    private void impact() {
        if(!(naga.level() instanceof ServerLevel level))return;
        Vec3 at=path.end();
        Set<UUID> held=Set.copyOf(captured.keySet());
        if(!countered){
            for(UUID id:held)if(level.getEntity(id) instanceof LivingEntity victim&&combat.validTarget(victim)){
                if(combat.block(victim,combat.poses().get(0).center())){counter();break;}
            }
            if(!countered){
                for(UUID id:held)if(level.getEntity(id) instanceof LivingEntity victim&&victim.isAlive())
                    capturedDamage(victim,at,NagaAction.AIR_HUNT.damage);
                for(var victim:level.getEntitiesOfClass(LivingEntity.class,new AABB(at,at).inflate(4.5,2.5,4.5)))
                    if(combat.validTarget(victim)&&!held.contains(victim.getUUID())&&victim.distanceToSqr(at)<25
                            &&!combat.block(victim,at)
                            &&level.clip(new ClipContext(at,victim.getEyePosition(),ClipContext.Block.COLLIDER,
                            ClipContext.Fluid.NONE,naga)).getType()==HitResult.Type.MISS)damage(victim,at,10);
            }
        }
        release(true);
        level.sendParticles(ParticleTypes.EXPLOSION,at.x,at.y-1,at.z,8,2,.2,2,.01);
        level.sendParticles(ParticleTypes.CLOUD,at.x,at.y-1.35,at.z,70,3,.1,3,.08);
        naga.playSound(SoundEvents.GENERIC_EXPLODE,3,.65F);
    }
    private void damage(LivingEntity victim,Vec3 source,float damage){
        victim.hurt(new DamageSource(naga.damageSources().mobAttack(naga).typeHolder(),naga,naga,source),damage);
    }
    private void capturedDamage(LivingEntity victim,Vec3 source,float damage){
        // Bypasses only the hurt cooldown: armor, resistance, enchantments and shields still apply.
        victim.hurt(new DamageSource(naga.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(GRAB_DAMAGE),naga,naga,source),damage);
    }
    public void release(boolean protectFall) {
        releasing=true;
        for(var passenger:List.copyOf(naga.getPassengers()))if(isCaptured(passenger)){
            passenger.stopRiding();passenger.fallDistance=0;
            Vec3 safe=safeRelease(passenger);
            if(passenger instanceof ServerPlayer player)player.connection.teleport(safe.x,safe.y,safe.z,player.getYRot(),player.getXRot());
            else passenger.setPos(safe);
            passenger.setDeltaMovement(Vec3.ZERO);
            if(protectFall&&passenger instanceof LivingEntity living)
                living.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING,100,0,false,false));
        }
        captured.clear();releasing=false;
    }
    private Vec3 safeRelease(Entity entity){
        if(entity.getY()>=groundY+.05&&naga.level().noCollision(entity,entity.getBoundingBox()))return entity.position();
        Vec3 base=path==null?naga.position():path.end();
        for(int r=0;r<5;r++)for(int angle=0;angle<8;angle++){
            Vec3 p=base.add(Math.cos(angle*Math.PI/4)*(r+1.5),0,Math.sin(angle*Math.PI/4)*(r+1.5));
            double floor=NagaTerrain.floor(naga,p.x,p.z,groundY);
            if(!Double.isFinite(floor))continue;
            p=new Vec3(p.x,floor+.15,p.z);
            if(naga.level().noCollision(entity,entity.getBoundingBox().move(p.subtract(entity.position()))))return p;
        }
        return new Vec3(base.x,groundY+3,base.z);
    }
    public void end() {
        release(true);path=null;arrival=departure=exit=null;
        if(ownsPhysics){naga.setNoGravity(oldGravity);naga.noPhysics=oldPhysics;ownsPhysics=false;}
    }
}
