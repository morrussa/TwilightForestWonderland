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
    public NagaAirAttack(Naga naga,NagaCombat combat){this.naga=naga;this.combat=combat;}
    public NagaAirPath path(){return path;}
    public boolean countered(){return countered;}
    public int capturedCount(){return captured.size();}
    public boolean releasing(){return releasing;}
    public double groundY(){return groundY;}
    public boolean prepare(LivingEntity target) {
        double floor=naga.getY();
        List<NagaAirPath.Target> targets=naga.level().getEntitiesOfClass(LivingEntity.class,naga.getBoundingBox().inflate(48,64,48))
                .stream().filter(combat::validTarget).map(e->new NagaAirPath.Target(e.getBoundingBox().getCenter(),
                        e.getDeltaMovement().multiply(1,0,1),Math.max(.5,e.getBbWidth()/2),e==target)).toList();
        var found=NagaAirPath.select(naga.position(),targets,(x,z)->NagaTerrain.floor(naga,x,z,floor),
                p->withinArena(p)&&naga.level().hasChunkAt(BlockPos.containing(p))
                        &&naga.level().noCollision(naga,new AABB(p.x-1.35,p.y-.8,p.z-1.35,p.x+1.35,p.y+1.2,p.z+1.35)),
                naga.getUUID().getLeastSignificantBits()%4096,candidate->supportedRecovery(candidate,floor));
        if(found.isEmpty())return false;
        path=found.get();groundY=floor;return true;
    }
    private boolean supportedRecovery(NagaAirPath candidate,double floor){
        float heading=combat.facing();
        var end=NagaSourceMotion.frame(NagaAction.EMERGE,NagaSourceMotion.sourceEnd(NagaAction.EMERGE));
        Vec3 origin=new Vec3(candidate.end().x,floor,candidate.end().z)
                .subtract(NagaRig.rotate(end.points().get(0).multiply(1,0,1),heading));
        Vec3 settledRoot=origin.add(NagaRig.rotate(end.root(),heading));
        var settled=NagaRig.idle(settledRoot,heading,combat.count(),0,
                (x,z)->NagaTerrain.floor(naga,x,z,floor));
        return NagaTerrain.clear(naga,settled,true);
    }
    private boolean withinArena(Vec3 p) {
        if(!naga.isRestrictionPointValid(naga.level().dimension()))return true;
        var home=naga.getRestrictionPoint().pos();
        return Math.abs(p.x-home.getX())<=42&&Math.abs(p.z-home.getZ())<=42&&p.y<=home.getY()+64;
    }
    public void begin() {
        release(false);touched.clear();countered=false;slam=false;
        if(!ownsPhysics){oldGravity=naga.isNoGravity();oldPhysics=naga.noPhysics;ownsPhysics=true;}
        naga.setDeltaMovement(Vec3.ZERO);naga.setNoGravity(true);naga.noPhysics=true;
    }
    public boolean isCaptured(Entity entity) {
        return captured.containsKey(entity.getUUID())||naga.level().isClientSide&&entity.getVehicle()==naga
                &&combat.action()==NagaAction.AIR_HUNT;
    }
    public boolean canCarry(Entity entity) {
        return combat.action()==NagaAction.AIR_HUNT&&!countered&&entity instanceof LivingEntity living&&combat.validTarget(living);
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
            level.sendParticles(ParticleTypes.CLOUD,p.x,groundY+.2,p.z,18,1.8,.1,1.8,.04);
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
        level.sendParticles(ParticleTypes.EXPLOSION,at.x,groundY+.5,at.z,8,2,.2,2,.01);
        level.sendParticles(ParticleTypes.CLOUD,at.x,groundY+.15,at.z,70,3,.1,3,.08);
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
        release(true);path=null;
        if(ownsPhysics){naga.setNoGravity(oldGravity);naga.noPhysics=oldPhysics;ownsPhysics=false;}
    }
}
