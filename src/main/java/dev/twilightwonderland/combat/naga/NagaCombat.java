package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.collision.OrientedBox;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import org.joml.Vector3d;
import twilightforest.entity.boss.Naga;
import twilightforest.entity.boss.NagaSegment;
import java.util.*;
import java.util.function.Consumer;

/** One authoritative whole-body motion, with reactive anticipation and committed contact windows. */
public final class NagaCombat {
    public static final float MAX_HEALTH = 500;
    private static final class HitTypes {
        private static final ResourceKey<DamageType> GRAB = ResourceKey.create(Registries.DAMAGE_TYPE,
                new ResourceLocation(TwilightWonderland.MOD_ID, "naga_grab"));
        private static final TagKey<DamageType> DIRECT_MELEE = TagKey.create(Registries.DAMAGE_TYPE,
                new ResourceLocation(TwilightWonderland.MOD_ID, "naga_direct_melee"));
    }
    private record OffBalance(long until, long readyAt) {}

    public record PartPose(Vec3 center, float yaw, float pitch) {
        public PartPose lerp(PartPose other, double t) {
            return new PartPose(center.lerp(other.center, t), yaw + Mth.wrapDegrees(other.yaw - yaw) * (float)t,
                    pitch + Mth.wrapDegrees(other.pitch - pitch) * (float)t);
        }
    }
    private final Naga naga;
    private final NagaTailState tail = new NagaTailState();
    private final NagaTactics tactics = new NagaTactics();
    private final NagaPressure pressure = new NagaPressure();
    private final NagaRivalRead rivalRead = new NagaRivalRead();
    private final NagaAirMemory airMemory = new NagaAirMemory();
    private NagaDive pressureDive;
    private UUID ambushTarget;
    private int pressureRetry, exitRetry, refugeAttempts;
    private int exitRevealAge = -1, retractFrom;
    private boolean refugeEvaded, repeatEruption, rivalAmbush;
    private final NagaAirAttack air;
    private final NagaNavigation navigation;
    private NagaRig.Surface planningSurface;
    private String lastRejection="";
    private boolean burrowRelocation,abortBurrow,retreatingFromExit,retreatingFromDive,retreatingFromFlight;
    private final Set<BlockPos> blockedObstructions=new LinkedHashSet<>();
    private int foliageCooldown;
    private int obstacleWarning,clearedObstacles;
    private NagaAction lastAttack=NagaAction.IDLE;
    private final Set<UUID> contacts = new HashSet<>();
    private final Map<UUID, Long> bodyContacts = new HashMap<>();
    private final Map<UUID, OffBalance> offBalance = new HashMap<>();
    private Consumer<NagaHit> hitObserver;
    private int holdCountersDenied, staggerCountersDenied;
    private final Set<String> scaleContacts = new HashSet<>();
    private final List<ResonantScale> scales = new ArrayList<>();
    private List<PartPose> poses = List.of(), previous = List.of(), stance = List.of();
    private NagaAction action = NagaAction.IDLE;
    private Vec3 anchor, actionRoot, lastRoot, aim = Vec3.ZERO, roarOrigin = Vec3.ZERO, roarHitOrigin = Vec3.ZERO;
    private float facing, headDamage, biteHealing;
    private int wallSweepRetry, rearReleases;
    private double rootScale = 1, stanceRearWeight = 1, idleAge, jaw = 5;
    private int age, sequence, restTicks, decisionDelay, strikeId;
    private int scaleBreaks, resonanceChain;
    private boolean opened, enraged, rageAnnounced, recovering, bodyDamage;
    private boolean reaction, failedMotion, stopping, damageReaction;
    private UUID decisionTarget;
    private NagaPoseHistory presentation;
    private double fan=.12;
    private boolean dismembered,completingEncounter;
    private float completionMaximum;
    private final long[] sectionHits=new long[12];
    private NagaCrawl crawl;
    private Vec3 crawlWaypoint;
    private boolean extendedStance, stanceMotion;
    private int blockedTravel, airRetry, attackProbeDelay, curlProbeDelay, damageStaggerGrace;
    private int emptyAttacks, missedOpportunities, flankTicks, flankSide=1;
    private boolean foundOpening, rivalFlank;
    private Vec3 attackWaypoint;
    private Vec3 recoveryOffset = Vec3.ZERO;
    private int rivalRecoverySteps;

    public NagaCombat(Naga naga) { this.naga = naga; air=new NagaAirAttack(naga,this);navigation=new NagaNavigation(naga); }
    public int routeReplans(){return navigation.replans();}
    public int rearReleases(){return rearReleases;}
    public int rejectedMoves(){return navigation.rejections();}
    public String lastRejection(){return lastRejection;}
    public int clearedObstacles(){return clearedObstacles;}
    public NagaAirAttack air(){return air;}
    public int rivalRecoverySteps() { return rivalRecoverySteps; }
    public int holdCountersDenied() { return holdCountersDenied; }
    public int staggerCountersDenied() { return staggerCountersDenied; }
    public void observeHits(Consumer<NagaHit> observer) { hitObserver = observer; }

    public boolean suppressesRetaliation(DamageSource source) {
        if (naga.level().isClientSide || !(source.getEntity() instanceof LivingEntity attacker)
                || attacker != source.getDirectEntity() || !source.is(HitTypes.DIRECT_MELEE)
                || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || !validTarget(attacker)) return false;
        if (attacker.getVehicle() == naga && air.isCaptured(attacker) && !air.releasing()) {
            holdCountersDenied++;
            return true;
        }
        var state = offBalance.get(attacker.getUUID());
        if (state == null || naga.level().getGameTime() >= state.until()) return false;
        staggerCountersDenied++;
        return true;
    }

    void unbalance(LivingEntity victim, int ticks) {
        if (!validTarget(victim) || !(naga.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        var state = offBalance.get(victim.getUUID());
        if (state != null && now < state.readyAt()) return;
        // No refresh in a combo, and a guaranteed gap after recovering.
        offBalance.put(victim.getUUID(), new OffBalance(now + ticks, now + ticks + 30));
        victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 1, false, false));
        Vec3 eye = victim.getEyePosition();
        level.sendParticles(ParticleTypes.CRIT, eye.x, eye.y + .25, eye.z, 10, .35, .15, .35, .06);
        victim.playSound(SoundEvents.RAVAGER_STUNNED, .7F, 1.45F);
    }

    public boolean dismembered(){return dismembered;}
    public boolean hasTailFan(){return count()==12&&!dismembered;}
    public int remainingRemnants(){return naga.level() instanceof ServerLevel level?NagaRemnantLedger.get(level).remaining(naga.getUUID()):0;}
    public float battleProgress(){
        if(!dismembered||!(naga.level() instanceof ServerLevel level))return naga.getHealth()/naga.getMaxHealth();
        return Mth.clamp(NagaRemnantLedger.get(level).health(naga.getUUID())/Math.max(1,completionMaximum),0,1);
    }
    public int airborneTicks(){return airMemory.ticks();}
    public double fan(){return fan;}
    public double renderFan(float partial) {
        return presentation == null ? fan : presentation.fan(naga.tickCount, partial);
    }
    public boolean hidden(){return action.concealed();}
    public boolean subterranean(){return hidden()||action==NagaAction.BURROW||action==NagaAction.AIR_HUNT
            ||action==NagaAction.EMERGE||action==NagaAction.RETRACT_EXIT;}
    public int count() { return tail.count(); }
    public NagaAction action() { return action; }
    public int age() { return age; }
    public int sequence() { return sequence; }
    public boolean busy() { return action != NagaAction.IDLE; }
    public boolean recovering() { return recovering; }
    public boolean hasPose() { return !poses.isEmpty(); }
    public boolean bodyDamage() { return bodyDamage; }
    public List<PartPose> poses() { return poses; }
    public Vec3 aim() { return aim; }
    public Vec3 roarOrigin() { return roarOrigin; }
    public Vec3 roarHitOrigin() { return roarHitOrigin; }
    public boolean enraged() { return enraged; }
    public int restTicks() { return restTicks; }
    public double jaw() { return jaw; }
    public float facing(){return facing;}
    public Vec3 anchor(){return anchor;}
    public boolean validTarget(LivingEntity target) {
        return target != null && target.isAlive() && target.level() == naga.level()
                && !(target instanceof Naga) && !(target instanceof NagaRemnant) && !(target instanceof Player p && (p.isCreative() || p.isSpectator()))
                && naga.isOtherEntityWithinHomeArea(target);
    }
    public static List<PartPose> interpolate(List<PartPose> a, List<PartPose> b, double t) {
        if (a.size() != b.size()) return b;
        List<PartPose> result = new ArrayList<>();
        for (int i = 0; i < b.size(); i++) result.add(interpolatePart(a.get(i),b.get(i),t,i));
        return List.copyOf(result);
    }
    /** A rotating block section must follow its contact arc between network samples too. */
    public static PartPose interpolatePart(PartPose a, PartPose b, double t, int part) {
        PartPose p = a.lerp(b,t);
        double floor = Math.min(NagaDimensions.box(a,part,false).boundsMin().y,NagaDimensions.box(b,part,false).boundsMin().y);
        double correction = Math.max(0,floor-NagaDimensions.box(p,part,false).boundsMin().y);
        return new PartPose(p.center().add(0,correction,0),p.yaw(),p.pitch());
    }
    public List<PartPose> renderPoses(float partial) {
        return presentation == null ? poses : presentation.poses(naga.tickCount, partial);
    }
    public double renderAge(float partial) {
        return presentation == null ? age : presentation.age(naga.tickCount, partial);
    }
    public double renderJaw(float partial) {
        return presentation == null ? jaw : presentation.jaw(naga.tickCount, partial);
    }
    public NagaAction renderAction(float partial) { return action; }
    private NagaRig.Surface surface() { return planningSurface!=null?planningSurface:NagaTerrain.surface(naga,naga.getY()); }
    private Vec3 headGround() { var p = poses.get(0).center(); return new Vec3(p.x, naga.getY(), p.z); }
    private float targetYaw(LivingEntity target) {
        Vec3 direction = target.position().subtract(extendedStance ? headGround() : anchor);
        return (float)Math.toDegrees(Math.atan2(-direction.x, direction.z));
    }
    public void tickDecision() {
        if(dismembered){stopMovement();return;}
        if (naga.level().isClientSide || !naga.isAlive() || !hasPose()) return;
        tactics.tick();
        navigation.tick();
        if(foliageCooldown>0)foliageCooldown--;
        if (restTicks > 0) restTicks--;
        if (decisionDelay > 0) decisionDelay--;
        if (attackProbeDelay > 0) attackProbeDelay--;
        if (curlProbeDelay > 0) curlProbeDelay--;
        if (airRetry > 0) airRetry--;
        if (damageStaggerGrace > 0) damageStaggerGrace--;
        if (flankTicks > 0) flankTicks--;
        if (pressureRetry > 0) pressureRetry--;
        if (wallSweepRetry > 0) wallSweepRetry--;
        long now = naga.level().getGameTime();
        if (now % 20 == 0) offBalance.values().removeIf(state -> now >= state.readyAt());
        scales.removeIf(s -> !s.isAlive());
        LivingEntity target = naga.getTarget();
        if(validTarget(target)){
            if(!target.getUUID().equals(decisionTarget)){
                airMemory.reset();decisionTarget=target.getUUID();resonanceChain=0;
                attackProbeDelay=curlProbeDelay=airRetry=0;
                tactics.resetRebuff();rivalRead.reset();emptyAttacks=missedOpportunities=flankTicks=0;attackWaypoint=null;rivalFlank=false;
            }
            air.track(target);
            boolean elevated=false;
            if(target.getY()>naga.getY()+2.8){
                double targetFloor=NagaTerrain.floor(naga,target.getX(),target.getZ(),target.getY());
                boolean suspended=!target.onGround()&&(!Double.isFinite(targetFloor)||target.getY()-targetFloor>3);
                boolean perchedOutOfReach=navigation.noRoute()||navigation.stalled()>24||blockedTravel>=10;
                elevated=suspended||perchedOutOfReach;
            }
            airMemory.tick(elevated&&!air.isCaptured(target));
        }else airMemory.tick(false);
        if(subterranean()){stopMovement();return;}
        if(action.turning()){stopMovement();return;}
        if (!validTarget(target)) { if (busy() && !reaction) cancel(); return; }
        boolean freeToAct = !busy() || crawl != null;
        boolean rival = rivalDuel(target);
        if (freeToAct && restTicks == 0 && decisionDelay == 0 && obstacleWarning == 0
                && (!rival || rivalRead.canSweep(now)) && tryWallSweep(target)) return;
        boolean safeToDive = freeToAct || action == NagaAction.STAGGER && damageReaction && age >= 24;
        if (safeToDive && restTicks == 0 && decisionDelay == 0 && pressureRetry == 0 && count() >= 6
                && target.getY() <= naga.getY() + NagaAirPath.MAX_RISE + 2
                && pressure.ready(now) && headGround().distanceTo(target.position()) < 46
                && tryPressureDive(target, false)) return;
        if (busy() && crawl == null) { stopMovement(); return; }
        if(obstacleWarning>0){
            stopMovement();
            if(obstacleWarning%3==0&&naga.level() instanceof ServerLevel level){
                int shown=0;
                for(var pos:blockedObstructions){
                    if(shown++>=6)break;
                    level.sendParticles(ParticleTypes.CLOUD,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,2,.25,.25,.25,.02);
                }
            }
            if(--obstacleWarning==0){
                if(ForgeEventFactory.getMobGriefingEvent(naga.level(),naga)){
                    int removed=0;
                    var targets=new LinkedHashSet<>(blockedObstructions);
                    for(var pos:blockedObstructions){
                        BlockPos above=pos.above();
                        if(NagaTerrain.breakableObstruction(naga,above))targets.add(above);
                    }
                    for(var pos:targets){
                        if(removed>=40)break;
                        if(NagaTerrain.breakableObstruction(naga,pos)&&twilightforest.util.EntityUtil.canDestroyBlock(naga.level(),pos,naga)
                                &&naga.level().destroyBlock(pos,false,naga))removed++;
                    }
                    clearedObstacles+=removed;
                }
                blockedObstructions.clear();
                blockedTravel=Math.min(blockedTravel,4);
                navigation.blocked();
                foliageCooldown=10;decisionDelay=1;
            }
            return;
        }
        if (restTicks > 0 || decisionDelay > 0) { stopMovement(); return; }
        double distance = headGround().distanceTo(target.position());
        if(foliageCooldown==0&&!blockedObstructions.isEmpty()&&(blockedTravel>=3||distance<16)
                &&ForgeEventFactory.getMobGriefingEvent(naga.level(),naga)){
            obstacleWarning=7;naga.playSound(twilightforest.init.TFSounds.NAGA_RATTLE.get(),1.6F,.6F);return;
        }
        boolean ragePending=!rageAnnounced&&naga.getHealth()<=naga.getMaxHealth()*.5F;
        if(ragePending)enraged=true;
        Vec3 forecast = target.position().add(air.predictedOffset(target, 18));
        if ((!opened || ragePending) && curlProbeDelay==0 && distance<NagaRoar.RANGE+2
                && NagaTactics.safeToRoar(distance,headGround().distanceTo(forecast),target.getBbWidth(),opened,threatening(target))
                && (naga.hasLineOfSight(target)||visibleThroughFoliage(poses.get(0).center(),target))){
            if(start(NagaAction.ROAR))return;
            curlProbeDelay=20;
        }
        boolean guardedRival = rival && rivalRead.frontClosed(now);
        if (guardedRival && rivalRead.sustainedDefense(now) && pressure.available(now) && pressureRetry == 0
                && count() >= 6 && distance < 24 && Math.abs(target.getY() - naga.getY()) < 3
                && tryPressureDive(target, true)) return;
        if (rivalFlank && !guardedRival) { rivalFlank = false; flankTicks = 0; attackWaypoint = null; }
        if (guardedRival || missedOpportunities>=8||emptyAttacks>=2||distance<13&&guardsHead(target)
                ||distance<18&&tactics.rebuffed()) chooseFlank(target, guardedRival);
        boolean circling=!guardedRival&&flankTicks>0&&tactics.rebuffed()&&facesSource(target,poses.get(0).center());
        float wanted = targetYaw(target);
        Vec3 intercept = target.position().add(air.predictedOffset(target, NagaAction.BITE.activeStart + 4))
                .subtract(extendedStance ? headGround() : anchor);
        float strikeHeading = (float)Math.toDegrees(Math.atan2(-intercept.x, intercept.z));
        double bearing=Math.abs(Mth.wrapDegrees(wanted-facing));
        double elevation=target.getBoundingBox().getCenter().y-poses.get(0).center().y;
        if(attackProbeDelay==0){
            attackProbeDelay=2;
            planningSurface=NagaTerrain.surface(naga,naga.getY());
            try{
                double biteBearing=distance<10.5?85:65;
                if(distance<12.5+target.getBbWidth()*.5&&(bearing<biteBearing||!extendedStance)&&elevation<5&&!guardsHead(target)){
                    float heading=aimedYaw(strikeHeading,distance<10.5?40F:28F);
                    boolean preferDouble=(enraged||lastAttack==NagaAction.BITE)&&tactics.ready(NagaAction.DOUBLE_BITE)
                            &&(!circling||!tactics.rebuffed(NagaAction.DOUBLE_BITE));
                    if(preferDouble&&tryBiteAction(NagaAction.DOUBLE_BITE,target,heading,enraged?1:2))return;
                    if(tactics.ready(NagaAction.BITE)&&(!circling||!tactics.rebuffed(NagaAction.BITE))
                            &&tryBiteAction(NagaAction.BITE,target,heading,1))return;
                    if(!preferDouble&&tactics.ready(NagaAction.DOUBLE_BITE)&&(!circling||!tactics.rebuffed(NagaAction.DOUBLE_BITE))
                            &&tryBiteAction(NagaAction.DOUBLE_BITE,target,heading,1))return;
                }
                if(distance<20&&hasTailFan()&&(!rival||guardedRival&&rivalRead.canSweep(now))
                        &&(!extendedStance||bearing>52||guardsHead(target))&&tactics.ready(NagaAction.TAIL)&&curlProbeDelay==0){
                    curlProbeDelay=14;
                    if(canReach(NagaAction.TAIL,target,facing,1)&&start(NagaAction.TAIL))return;
                }
                // Native coil turns are a committed manoeuvre. A moving target is followed by the crawl.
                if(!extendedStance&&bearing>70&&blockedTravel>=8
                        &&air.predictedOffset(target,10).horizontalDistance()<1.2&&tryTurn(target))return;

                if(airRetry==0&&target.getY()>naga.getY()+2.8&&target.getY()<=naga.getY()+NagaAirPath.MAX_RISE+2&&distance<46&&count()>=6
                        &&(airMemory.ticks()>20||blockedTravel>=10||navigation.stalled()>32||navigation.noRoute())
                        &&(tactics.ready(NagaAction.BURROW)||airMemory.persistent())){
                    if(start(NagaAction.BURROW))return;
                    airRetry=24;
                }
                if(scales.stream().anyMatch(s->s.readyForResonance()&&s.distanceToSqr(target)<30.25)
                        ||scaleBreaks>=2&&resonanceChain>0){
                    if(tactics.ready(NagaAction.RESONATE)&&start(NagaAction.RESONATE))return;
                }
                float chargeHeading=aimedYaw(wanted,32F);
                if(distance>=9.5&&distance<26&&bearing<42&&!circling&&!guardsHead(target)
                        &&tactics.ready(NagaAction.CHARGE)&&chargeOpening(target,chargeHeading,distance)
                        &&canReach(NagaAction.CHARGE,target,chargeHeading,1)&&begin(NagaAction.CHARGE,chargeHeading,1,false))return;
                if(scales.isEmpty()&&hasTailFan()&&distance>8.5&&distance<26&&tactics.ready(NagaAction.SCATTER)
                        &&(target.isBlocking()||blockedTravel>=8&&elevation<3
                        ||distance>=16.5&&bearing<75&&(enraged||lastAttack!=NagaAction.SCATTER))
                        &&curlProbeDelay==0){
                    curlProbeDelay=28;
                    if(start(NagaAction.SCATTER))return;
                }
            }finally{
                planningSurface=null;
            }
            if(distance<10&&elevation<4)missedOpportunities++;
            else missedOpportunities=0;
        }
        boolean stuckInTerrain=blockedTravel>=32
                ||(navigation.stalled()>=75&&distance>10&&(blockedTravel>=6||navigation.noRoute()));
        if(stuckInTerrain&&airRetry==0&&count()>=6&&tactics.ready(NagaAction.BURROW)){
            airRetry=40;
            if(air.prepareRelocation(target)){
                air.begin();
                abortBurrow=false;
                begin(NagaAction.BURROW,facing,1,true);
                tactics.startedRelocation();
                burrowRelocation=true;
                return;
            }
        }
        // Lead pursuit a little too: stopping near the current target creates an endless
        // stop/start chase when the predicted bite is still beyond reach.
        crawlWaypoint=navigation.waypoint(flankTicks>0&&attackWaypoint!=null?attackWaypoint
                :target.position().add(air.predictedOffset(target,10).multiply(1,0,1)));
        if(crawl==null){
            crawl=new NagaCrawl(poses,facing,NagaTerrain.roomToUnfold(naga,poses));
            extendedStance=true;
            enterAction(NagaAction.ADVANCE);
        }
    }
    private boolean threatening(LivingEntity target) {
        return target instanceof Player || target instanceof Mob mob && mob.getTarget() == naga;
    }
    private boolean rivalDuel(LivingEntity target) {
        if (!(target instanceof Mob mob) || !target.isAlive() || target != naga.getTarget() || mob.getTarget() != naga
                || !target.getType().is(Tags.EntityTypes.BOSSES) || naga.isAlliedTo(target)
                || !(naga.level() instanceof ServerLevel level)) return false;
        for (var player : level.players()) {
            if (player.isAlive() && !player.isCreative() && !player.isSpectator() && naga.isOtherEntityWithinHomeArea(player)
                    && (naga.isRestrictionPointValid(level.dimension()) || naga.distanceToSqr(player) <= 48 * 48)) return false;
        }
        return true;
    }
    private boolean learnedFront(LivingEntity target) {
        return rivalRead.frontClosed(naga.level().getGameTime()) && rivalDuel(target);
    }
    boolean watchesApproach(LivingEntity target) {
        return threatening(target) || target.isBlocking();
    }
    private boolean guardsHead(LivingEntity target) {
        return target.isBlocking() && facesSource(target, poses.get(0).center());
    }
    private void chooseFlank(LivingEntity target, boolean guardedRival) {
        if(flankTicks>0&&(!guardedRival||rivalFlank))return;
        Vec3 forecast=target.position().add(air.predictedOffset(target,10).multiply(1,0,1));
        Vec3 away=headGround().subtract(forecast).multiply(1,0,1).normalize();
        if(away.lengthSqr()<.5)away=NagaRig.forward(facing).scale(-1);
        double angle=guardedRival?62:guardsHead(target)||tactics.rebuffed()?88:65;
        double radius=(guardedRival?7.5:5.2)+target.getBbWidth()*.5;
        int preferred=flankSide;
        if(guardedRival){
            var forward=NagaRig.forward(facing);
            var a=forecast.add(NagaRig.rotate(away,(float)angle).scale(radius)).subtract(headGround()).multiply(1,0,1).normalize();
            var b=forecast.add(NagaRig.rotate(away,(float)-angle).scale(radius)).subtract(headGround()).multiply(1,0,1).normalize();
            preferred=a.dot(forward)>b.dot(forward)?1:-1;
        }
        for(int side:new int[]{preferred,-preferred}){
            Vec3 point=forecast.add(NagaRig.rotate(away,(float)(side*angle)).scale(radius));
            double floor=NagaTerrain.floor(naga,point.x,point.z,naga.getY());
            if(!Double.isFinite(floor)||Math.abs(floor-naga.getY())>3)continue;
            if(naga.isRestrictionPointValid(naga.level().dimension())){
                var home=naga.getRestrictionPoint().pos();
                if(Math.abs(point.x-home.getX())>=41||Math.abs(point.z-home.getZ())>=41)continue;
            }
            if(naga.level().getBlockCollisions(naga,new AABB(point.x-1.5,floor+.08,point.z-1.5,
                    point.x+1.5,floor+3,point.z+1.5)).iterator().hasNext())continue;
            attackWaypoint=new Vec3(point.x,floor,point.z);
            rivalFlank=guardedRival;
            flankSide=-side;flankTicks=guardedRival?22:20;emptyAttacks=missedOpportunities=0;
            return;
        }
    }
    private boolean tryWallSweep(LivingEntity target) {
        if(wallSweepRetry>0||!hasTailFan()||!tactics.ready(NagaAction.TAIL)
                ||headGround().distanceToSqr(target.position())>20*20)return false;
        wallSweepRetry=10;
        if(!NagaTailImpact.wallNearby(target))return false;
        planningSurface=NagaTerrain.surface(naga,naga.getY());
        try{
            return canReach(NagaAction.TAIL,target,facing,1,1,true)&&begin(NagaAction.TAIL,facing,1,false);
        }finally{planningSurface=null;}
    }
    private boolean chargeOpening(LivingEntity target,float heading,double distance) {
        if (threatening(target) && !air.readsMotion(target) && (distance < 12 || distance > 24)) return false;
        var start=air.predictedOffset(target,NagaAction.CHARGE.activeStart);
        var late=air.predictedOffset(target,NagaAction.CHARGE.activeStart+6);
        return NagaTactics.chargeLane(start,late,NagaRig.forward(heading),distance,target.getBbWidth(),threatening(target));
    }
    private float aimedYaw(float wanted) {
        return aimedYaw(wanted, 25);
    }
    private float aimedYaw(float wanted, float maxClamp) {
        return facing + Mth.clamp(Mth.wrapDegrees(wanted - facing), -maxClamp, maxClamp);
    }
    private boolean tryBiteAction(NagaAction biteAction, LivingEntity target, float heading, int requiredContacts) {
        double[] amplitudes = extendedStance ? new double[]{1, .70, .44} : new double[]{1, .72};
        double[] rearWeights = extendedStance ? new double[]{1.0, .18} : new double[]{1.0};
        float[] trims = new float[]{0, 12, -12};
        for (double rearWeight : rearWeights) {
            for (double amplitude : amplitudes) {
                for (float trim : trims) {
                    float candidateHeading = Mth.wrapDegrees(heading + trim);
                    if (canReach(biteAction, target, candidateHeading, amplitude, requiredContacts, false, rearWeight)
                            && begin(biteAction, candidateHeading, amplitude, false, rearWeight)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
    private int shredLeaves(Collection<BlockPos> leaves) {
        if (leaves == null || leaves.isEmpty() || !ForgeEventFactory.getMobGriefingEvent(naga.level(), naga)) return 0;
        int removed = 0;
        for (var pos : leaves) {
            if (NagaTerrain.breakableLeaf(naga, pos)
                    && twilightforest.util.EntityUtil.canDestroyBlock(naga.level(), pos, naga)
                    && naga.level().destroyBlock(pos, false, naga)) {
                removed++;
            }
        }
        clearedObstacles += removed;
        return removed;
    }
    private void tickCrawl() {
        if(crawlWaypoint==null||obstacleWarning>0||decisionDelay>0)return;
        Vec3 nextHead=crawl.centerline();
        Vec3 delta=crawlWaypoint.subtract(nextHead);
        float desired=(float)Math.toDegrees(Math.atan2(-delta.x,delta.z));
        float turn=Mth.wrapDegrees(desired-crawl.yaw());
        float maxTurn=Math.abs(turn)>45?16F:12F;
        float base=crawl.yaw()+Mth.clamp(turn,-maxTurn,maxTurn);
        double stride=(enraged?.66:.56)*(Math.abs(turn)>80?.60:Math.abs(turn)>45?.78:1);
        double chaseRoom=delta.horizontalDistance()>12?.68:1.0;
        NagaRig.Surface ground=surface();
        boolean canBreak=ForgeEventFactory.getMobGriefingEvent(naga.level(),naga);
        float turnLimit=blockedTravel>=8?65:28;
        var alternatives=blockedTravel>=8?new float[]{0,25,-25,45,-45,65,-65}:new float[]{0,13,-13,26,-26};
        NagaCrawl.Step rearProbe=null;
        int pinned=-1;
        for(int attempt=0;attempt<=alternatives.length;attempt++){
            float alternate=attempt==0?0:alternatives[attempt-1];
            double room=attempt==0?chaseRoom:attempt==1?.28:.7;
            float heading=Mth.wrapDegrees(crawl.yaw()+Mth.clamp(base+alternate-crawl.yaw(),-turnLimit,turnLimit));
            var step=crawl.probe(heading,stride,poses,ground,room);
            if(step!=null){
                if(NagaTerrain.step(naga,poses,step.poses(),2.2,ground)){
                    crawl.commit(step);
                    commitTravel(step.poses(),step.yaw());
                    return;
                }
                if(canBreak){
                    var leavesOnly=NagaTerrain.blockingLeavesOnlySweep(naga,poses,step.poses());
                    if(leavesOnly!=null&&!leavesOnly.isEmpty()&&shredLeaves(leavesOnly)>0){
                        ground=surface();
                        if(NagaTerrain.step(naga,poses,step.poses(),2.2,ground)){
                            crawl.commit(step);
                            commitTravel(step.poses(),step.yaw());
                            return;
                        }
                    }
                }
                if(blockedTravel>=4&&blockedObstructions.size()<40)
                    blockedObstructions.addAll(NagaTerrain.blockingObstructions(naga,step.poses(),true));
            }
        }
        if(blockedTravel>=2)for(float offset:new float[]{0,-24,24})for(double speed:new double[]{.23,.12}){
            float heading=crawl.yaw()+Mth.clamp(base+offset-crawl.yaw(),-turnLimit,turnLimit);
            var step=crawl.probe(heading,speed,poses,ground,.1);
            if(step==null)continue;
            if(NagaTerrain.step(naga,poses,step.poses(),2.2,ground)){
                crawl.commit(step);
                commitTravel(step.poses(),step.yaw());
                return;
            }
            if(canBreak){
                var leavesOnly=NagaTerrain.blockingLeavesOnlySweep(naga,poses,step.poses());
                if(leavesOnly!=null&&!leavesOnly.isEmpty()&&shredLeaves(leavesOnly)>0){
                    ground=surface();
                    if(NagaTerrain.step(naga,poses,step.poses(),2.2,ground)){
                        crawl.commit(step);
                        commitTravel(step.poses(),step.yaw());
                        return;
                    }
                }
            }
            if(rearProbe==null){
                pinned=NagaTerrain.obstructedRear(naga,poses,step.poses());
                if(pinned>=0)rearProbe=step;
            }
        }
        if(rearProbe!=null)for(double side:new double[]{-.34,.34,-.58,.58,0}){
            var next=NagaCrawl.releaseRear(rearProbe,poses,ground,Math.max(7,pinned-1),side);
            if(!NagaTerrain.step(naga,poses,next,1.1,ground)
                    ||!NagaTerrain.clear(naga,NagaCombat.interpolate(poses,next,.5),false))continue;
            // Start the following trail at the released spine, not at the points inside the obstacle.
            crawl=new NagaCrawl(next,rearProbe.yaw(),false);
            blockedObstructions.clear();
            rearReleases++;
            commitTravel(next,rearProbe.yaw());
            return;
        }
        blockedTravel++;
        if(blockedTravel==1||blockedTravel%8==0){
            navigation.blocked();
            var step=crawl.probe(base,stride,poses,ground);
            if(step!=null){
                if(canBreak)shredLeaves(NagaTerrain.touchingLeaves(naga,step.poses()));
                lastRejection="ground travel "+NagaTerrain.rejection(naga,poses,step.poses());
                if(blockedObstructions.size()<40)
                    blockedObstructions.addAll(NagaTerrain.blockingObstructions(naga,step.poses(),true));
            }
        }
    }
    private void commitTravel(List<PartPose> next, float heading) {
        poses=next;
        facing=heading;
        var offset=NagaSourceMotion.idle(0).points().get(0).multiply(1,0,1);
        anchor=headGround().subtract(NagaRig.rotate(offset,facing));
        age=age%action.duration+1;
        jaw+=(NagaSourceMotion.jaw(NagaAction.IDLE,age)-jaw)*.2;
        blockedTravel=Math.max(0,blockedTravel-3);
        grazeBody();
    }
    private double turnError(NagaAction turn,LivingEntity target){
        Vec3 end=anchor.add(NagaRig.rotate(NagaSourceMotion.endOffset(turn),facing));
        Vec3 direction=target.position().subtract(end);
        float heading=(float)Math.toDegrees(Math.atan2(-direction.x,direction.z));
        return Math.abs(Mth.wrapDegrees(heading-facing-NagaSourceMotion.endYaw(turn)));
    }
    private boolean tryTurn(LivingEntity target){
        if(!validTarget(target))return false;
        double current=Math.abs(Mth.wrapDegrees(targetYaw(target)-facing));
        if(current<=70)return false;
        NagaAction first=turnError(NagaAction.TURN_LEFT,target)<turnError(NagaAction.TURN_RIGHT,target)
                ?NagaAction.TURN_LEFT:NagaAction.TURN_RIGHT;
        NagaAction second=first==NagaAction.TURN_LEFT?NagaAction.TURN_RIGHT:NagaAction.TURN_LEFT;
        for(var turn:new NagaAction[]{first,second})
            if(turnError(turn,target)<current-5&&begin(turn,facing,1,false))return true;
        return false;
    }
    private List<PartPose> planned(NagaAction next, double tick, float heading, double scale) {
        return planned(next, tick, heading, scale, 1.0);
    }
    private List<PartPose> planned(NagaAction next, double tick, float heading, double scale, double rearWeight) {
        var currentTarget=naga.getTarget();
        Vec3 target=actionAim(currentTarget,next);
        if(usesStance(next))return NagaRig.stanceAction(poses,next,(int)tick,heading,surface(),target,scale,rearWeight);
        return NagaRig.action(poses, next, tick, heading, anchor, scale, surface(), target);
    }
    private boolean usesStance(NagaAction next){
        return extendedStance&&(next==NagaAction.BITE||next==NagaAction.DOUBLE_BITE||next==NagaAction.ROAR
                ||next==NagaAction.STAGGER||next==NagaAction.RESONATE);
    }
    private Vec3 actionAim(LivingEntity target,NagaAction next){
        if(!validTarget(target))return headGround().add(NagaRig.forward(facing).scale(8)).add(0,1,0);
        Vec3 base=usesStance(next)&&(next==NagaAction.BITE||next==NagaAction.DOUBLE_BITE)
                ?target.getBoundingBox().getCenter():target.position();
        return next.activeStart >= 0 ? base.add(air.predictedOffset(target,next.activeStart+4)) : base;
    }
    private boolean canReach(NagaAction next, LivingEntity target, float heading, double scale) {
        return canReach(next,target,heading,scale,1);
    }
    private boolean canReach(NagaAction next, LivingEntity target, float heading, double scale, int requiredContacts) {
        return canReach(next,target,heading,scale,requiredContacts,false);
    }
    private boolean canReach(NagaAction next, LivingEntity target, float heading, double scale, int requiredContacts, boolean wall) {
        return canReach(next, target, heading, scale, requiredContacts, wall, 1.0);
    }
    private boolean canReach(NagaAction next, LivingEntity target, float heading, double scale, int requiredContacts, boolean wall, double rearWeight) {
        if (next!=NagaAction.TAIL&&!visibleThroughFoliage(poses.get(0).center(),target)&&!naga.hasLineOfSight(target)) return false;
        int first = next == NagaAction.TAIL ? Math.max(8, count() - 3) : 0, last = next == NagaAction.TAIL ? count() : 0;
        boolean guardedRival = learnedFront(target);
        int contacts=0,lastStrike=0,consecutive=0;
        for (int tick = next.activeStart; tick < next.lastActiveTick(); tick++) {
            int strike=next.strike(tick);
            if (strike==0||strike==lastStrike) { consecutive=0; continue; }
            Vec3 offset=air.predictedOffset(target,tick);
            var predicted=target.getBoundingBox().move(offset);
            var targetBox=axisBox(predicted);
            var a = planned(next, tick - 1, heading, scale, rearWeight); var b = planned(next, tick, heading, scale, rearWeight);
            if (a.isEmpty() || b.isEmpty()) return false;
            boolean intersects=false;
            sweep: for (int part = first; part <= last; part++) {
                int samples=sweepSamples(a.get(part),b.get(part));
                for (int sample = 0; sample <= samples; sample++) {
                    var p=interpolatePart(a.get(part),b.get(part),sample/(double)samples,part);
                    if(NagaDimensions.box(p,part,true).intersects(targetBox)&&visibleThroughFoliage(p.center(),predicted.getCenter())){
                        if (guardedRival && sourceBearing(target, p.center().subtract(offset)) > .2) return false;
                        if(wall){
                            if(target.isBlocking()&&facesSource(target,p.center().subtract(offset)))return false;
                            Vec3 push=NagaTailImpact.direction(b.get(part).center().subtract(a.get(part).center()),
                                    p.center(),target.position().add(offset));
                            return NagaTailImpact.wallOpportunity(target,predicted,push);
                        }
                        intersects=true;
                        break sweep;
                    }
                }
            }
            consecutive=intersects?consecutive+1:0;
            // A grazing prediction isn't worth a long committed charge.
            if(consecutive>=(next==NagaAction.CHARGE?3:1)){
                lastStrike=strike;
                if(++contacts>=requiredContacts)return true;
            }
        }
        return false;
    }
    public boolean start(NagaAction next) {
        if (naga.level().isClientSide || !hasPose()||dismembered) return false;
        if (next == NagaAction.IDLE) { cancel(); return true; }
        if (busy() && crawl==null || next == NagaAction.TAIL && !hasTailFan() || next == NagaAction.SCATTER && !hasTailFan()) return false;
        var target = naga.getTarget();
        if(next==NagaAction.OBSERVE){observe();return true;}
        if(next.turning())return begin(next,facing,1,false);
        if(next==NagaAction.AIR_HUNT||next.concealed()||next==NagaAction.EMERGE||next==NagaAction.RETRACT_EXIT)return false;
        if(next==NagaAction.BURROW){
            if(count()<6||!validTarget(target)||!air.prepare(target))return false;
            burrowRelocation=abortBurrow=false;
            air.begin();
            return begin(next,facing,1,true);
        }
        float heading = next == NagaAction.TAIL || !validTarget(target) ? facing : aimedYaw(targetYaw(target));
        if(validTarget(target)&&(next==NagaAction.BITE||next==NagaAction.DOUBLE_BITE)){
            Vec3 direction=actionAim(target,next).subtract(extendedStance?headGround():anchor);
            heading=aimedYaw((float)Math.toDegrees(Math.atan2(-direction.x,direction.z)));
        }
        return begin(next, heading, 1, false);
    }
    private boolean tryPressureDive(LivingEntity target, boolean forRival) {
        pressureRetry=12;
        var dive=NagaDive.plan(naga,poses,facing);
        if(dive==null)return false;
        air.begin();
        pressureDive=dive;ambushTarget=target.getUUID();repeatEruption=forRival;rivalAmbush=forRival;
        burrowRelocation=abortBurrow=retreatingFromDive=retreatingFromFlight=false;
        pressure.spent(naga.level().getGameTime());
        if (!forRival) enraged=true;
        return begin(NagaAction.BURROW,facing,1,true);
    }
    private boolean begin(NagaAction next, float heading, double scale, boolean forced) {
        return begin(next, heading, scale, forced, 1.0);
    }
    private boolean begin(NagaAction next, float heading, double scale, boolean forced, double rearWeight) {
        if (!forced&&!preflight(next,heading,scale,rearWeight)) {
            if(next.locomotion()||next.turning())navigation.blocked();
            return false;
        }
        stance = poses; actionRoot = anchor; rootScale = scale; stanceRearWeight = rearWeight; facing = heading;
        stanceMotion=usesStance(next);
        crawl=null;crawlWaypoint=null;blockedTravel=0;
        missedOpportunities=flankTicks=0;attackWaypoint=null;
        blockedObstructions.clear();
        enterAction(next);
        aim = actionAim(naga.getTarget(),next);
        tactics.started(next);
        if (next == NagaAction.ROAR) {
            opened = true;
            if (naga.getHealth() <= naga.getMaxHealth() * .5F) { enraged = true; rageAnnounced = true; }
            roarOrigin = roarHitOrigin = Vec3.ZERO;
        }
        if (!next.locomotion()&&!next.turning()) {
            if(next.activeStart>=0||next==NagaAction.SCATTER||next==NagaAction.RESONATE)lastAttack=next;
            naga.playSound(twilightforest.init.TFSounds.NAGA_RATTLE.get(), 1.1F, next == NagaAction.DOUBLE_BITE ? 1.35F : .8F);
        }
        stopMovement();
        return true;
    }
    /** Every server action starts a new clock and owns fresh contact/reaction state. */
    private void enterAction(NagaAction next) {
        enterAction(next, 0);
    }
    private void enterAction(NagaAction next, int startAge) {
        action = next;
        age = startAge;
        sequence++;
        contacts.clear();
        strikeId = 0;
        headDamage = biteHealing = 0;
        foundOpening = false;
        restTicks = 0;
        recovering = failedMotion = stopping = damageReaction = false;
        reaction = next == NagaAction.STAGGER;
        recoveryOffset = Vec3.ZERO;
        naga.setDazed(reaction);
        naga.setCharging(false);
    }
    private void enterIdle(int recoveryTicks) {
        enterAction(NagaAction.IDLE);
        restTicks = recoveryTicks;
        attackProbeDelay = decisionDelay = 0;
        idleAge = 0;
        stance = List.of();
        stanceMotion = false;
        stanceRearWeight = 1.0;
        crawl = null;
        crawlWaypoint = null;
    }
    /** A burrow/flight/exit sequence outlives its individual actions and ends as a unit. */
    private void endAirSequence() {
        air.end();
        pressureDive = null;
        ambushTarget = null;
        burrowRelocation = abortBurrow = rivalAmbush = repeatEruption = refugeEvaded = false;
        retreatingFromExit = retreatingFromDive = retreatingFromFlight = false;
        exitRetry = refugeAttempts = retractFrom = 0;
        exitRevealAge = -1;
    }
    private void resetMotion() {
        endAirSequence();
        enterIdle(0);
        extendedStance = false;
        blockedTravel = obstacleWarning = 0;
        blockedObstructions.clear();
    }
    private boolean preflight(NagaAction next,float heading,double scale,double rearWeight){
        var previousSurface=planningSurface;
        if(planningSurface==null)planningSurface=NagaTerrain.surface(naga,naga.getY());
        boolean canBreak=ForgeEventFactory.getMobGriefingEvent(naga.level(),naga);
        Set<BlockPos> pendingLeaves=new LinkedHashSet<>();
        try{
            List<PartPose> before = poses;
            double limit = NagaSourceMotion.maximumStep(next, count());
            for (int tick = 1; tick <= next.duration; tick++) {
                var frame = planned(next, tick, heading, scale, rearWeight);
                if (!NagaTerrain.step(naga, before, frame, limit, planningSurface)) {
                    if (canBreak && !frame.isEmpty()) {
                        var frameLeaves = NagaTerrain.blockingLeavesOnlySweep(naga, before, frame);
                        if (frameLeaves != null && !frameLeaves.isEmpty()) {
                            pendingLeaves.addAll(frameLeaves);
                            before = frame;
                            continue;
                        }
                    }
                    if(blockedObstructions.size()<48){
                        blockedObstructions.addAll(NagaTerrain.blockingObstructions(naga,frame,true));
                        if(before.size()==frame.size())for(double t:new double[]{.25,.5,.75})
                            blockedObstructions.addAll(NagaTerrain.blockingObstructions(naga,NagaCombat.interpolate(before,frame,t),true));
                        if(naga.isRestrictionPointValid(naga.level().dimension()))
                            for(int future=tick+6;future<next.duration&&blockedObstructions.size()<48;future+=8)
                                blockedObstructions.addAll(NagaTerrain.blockingObstructions(naga,planned(next,future,heading,scale,rearWeight),true));
                    }
                    lastRejection=next+"@"+tick+" "+NagaTerrain.rejection(naga,before,frame);return false;
                }
                before = frame;
            }
            if (!pendingLeaves.isEmpty()) {
                shredLeaves(pendingLeaves);
                planningSurface = NagaTerrain.surface(naga, naga.getY());
                List<PartPose> verifyBefore = poses;
                for (int tick = 1; tick <= next.duration; tick++) {
                    var frame = planned(next, tick, heading, scale, rearWeight);
                    if (!NagaTerrain.step(naga, verifyBefore, frame, limit, planningSurface)) {
                        lastRejection=next+"@"+tick+" "+NagaTerrain.rejection(naga,verifyBefore,frame);
                        return false;
                    }
                    verifyBefore = frame;
                }
            }
            return true;
        }finally{planningSurface=previousSurface;}
    }
    public void cancel() {
        if(dismembered){stopMovement();return;}
        if(subterranean()){abortAir();return;}
        if(crawl!=null){
            enterIdle(0);
            stopMovement();
            return;
        }
        if (!busy() || stopping) { stopMovement(); return; }
        // Advance into a native reaction instead of rewinding the attack like a video.
        begin(NagaAction.STAGGER, facing, 0, true);
        recovering = true; stopping = true;
    }
    public void stagger() {
        if(dismembered)return;
        if(subterranean()){air.counter(); if(action==NagaAction.BURROW||hidden())abortAir();return;}
        if (hasPose()) { begin(NagaAction.STAGGER, facing, 0, true); recovering = true; stopping = true; }
    }
    public void onDamage(DamageSource source, float damage) {
        if (!naga.isAlive() || dismembered || hidden() || damage <= 0) return;
        if (source.getEntity() instanceof LivingEntity attacker && validTarget(attacker) && !naga.isAlliedTo(attacker))
            pressure.hurt(naga.level().getGameTime(),damage,naga.getMaxHealth());
        onHeadDamage(damage);
    }
    public void onHeadDamage(float damage) {
        if (ambushTarget!=null && subterranean()) return; // The committed ambush takes damage but only guards can flinch it.
        if (bodyDamage || damage <= 0 || !busy() || reaction || crawl!=null || damageStaggerGrace>0) return;
        headDamage += damage;
        if (headDamage >= Math.max(8, naga.getMaxHealth() * .0495F)) {
            stagger();
            damageReaction=true;
            // Damage still applies. Only repeated damage flinches are delayed; shields bypass this.
            damageStaggerGrace=NagaAction.STAGGER.duration+200;
        }
    }
    public void stopMovement() {
        naga.getNavigation().stop();NagaMoveControl.stop(naga);
        if(subterranean())naga.setDeltaMovement(Vec3.ZERO);
    }
    public void updateBody() {
        if (naga.level().isClientSide) { applyBody(); return; }
        if (!naga.isAlive()) { cleanUp(); return; }
        if(dismembered){tickRemnants();return;}
        previous = poses;
        if (lastRoot == null || naga.position().distanceToSqr(lastRoot) > 64) {
            resetMotion();
            facing = naga.getYRot();
            Vec3 headOffset = NagaRig.rotate(NagaSourceMotion.idle(0).points().get(0).multiply(1,0,1), facing);
            anchor = naga.position().subtract(headOffset);
            var ground = surface();
            poses = NagaRig.idle(anchor, facing, count(), 0, ground);
            if (!NagaTerrain.clear(naga, poses, true, ground)) {
                initializeClearSpawnPose(ground);
            }
            previous = poses;
        }
        if (!hasPose()) { lastRoot = naga.position(); return; }
        stopMovement();
        if(subterranean()){
            tickAir();
        }else if(crawl!=null){
            tickCrawl();
        }else if(action==NagaAction.OBSERVE){
            age++;
            var next=NagaRig.observe(stance,age,facing,anchor,surface());
            if(NagaTerrain.step(naga,poses,next,3))poses=next;
            jaw += (NagaSourceMotion.jaw(NagaAction.IDLE,age)-jaw)*.15;
            if(age>=(validTarget(naga.getTarget())?8:NagaAction.OBSERVE.duration)){
                enterIdle(0);
            }
        }else if (busy()) {
            var target = naga.getTarget();
            boolean hurry = !reaction && validTarget(target) && NagaTactics.canHurry(action, age,
                    enraged || threatening(target) && target.distanceToSqr(naga) < 34 * 34);
            int nextAge = Math.min(action.duration,age+(damageReaction||hurry?2:1));
            // Anticipation can turn firmly before the committed contact lock; double bites also re-track between snaps.
            float proposedFacing = facing;
            Vec3 proposedAim=aim;
            boolean firstWindup = (action == NagaAction.BITE || action == NagaAction.DOUBLE_BITE)
                    && nextAge < Math.max(NagaSourceMotion.entry(action), action.activeStart - 8);
            boolean secondWindup = action == NagaAction.DOUBLE_BITE && stanceMotion
                    && nextAge >= action.activeEnd && nextAge < 51;
            if ((firstWindup || secondWindup) && validTarget(target)) {
                int targetContactTick = secondWindup ? 59 : action.activeStart + 4;
                Vec3 base=stanceMotion?target.getBoundingBox().getCenter():target.position();
                Vec3 forecast=base.add(air.predictedOffset(target,Math.max(0,targetContactTick-nextAge)));
                Vec3 direction=forecast.subtract(stanceMotion?headGround():anchor);
                float desired=(float)Math.toDegrees(Math.atan2(-direction.x,direction.z));
                float maxTurn = secondWindup ? 3.0F : 2.4F;
                proposedFacing += Mth.clamp(Mth.wrapDegrees(desired - facing), -maxTurn, maxTurn);
                proposedAim=aim.lerp(forecast, secondWindup ? .60 : .55);
            }
            NagaRig.Surface ground=surface();
            double stepLimit=NagaSourceMotion.maximumStep(action,count());
            boolean canBreak=ForgeEventFactory.getMobGriefingEvent(naga.level(),naga);
            if(!failedMotion&&(proposedFacing!=facing||!proposedAim.equals(aim))
                    &&!canTrackTrajectory(nextAge,proposedFacing,proposedAim,ground,canBreak)){
                proposedFacing=facing;
                proposedAim=aim;
            }
            var next=motion(nextAge,proposedFacing,proposedAim,ground);
            boolean legal=!failedMotion&&NagaTerrain.step(naga,poses,next,hurry?Math.min(3.2,stepLimit):stepLimit,ground);
            if(!legal&&!failedMotion&&canBreak){
                var leavesOnly=NagaTerrain.blockingLeavesOnlySweep(naga,poses,next);
                if(leavesOnly!=null&&!leavesOnly.isEmpty()&&shredLeaves(leavesOnly)>0){
                    ground=surface();
                    legal=NagaTerrain.step(naga,poses,next,hurry?Math.min(3.2,stepLimit):stepLimit,ground);
                }
            }
            if(legal&&hurry&&nextAge>age+1){
                var between=motion(age+1,proposedFacing,proposedAim,ground);
                legal=NagaTerrain.step(naga,poses,between,stepLimit,ground)
                        &&NagaTerrain.step(naga,between,next,stepLimit,ground);
            }
            if(hurry&&!legal&&!failedMotion){
                hurry=false;nextAge=age+1;next=motion(nextAge,proposedFacing,proposedAim,ground);
                legal=NagaTerrain.step(naga,poses,next,stepLimit,ground);
            }
            if(!legal&&!failedMotion&&(proposedFacing!=facing||!proposedAim.equals(aim))){
                // A target juking behind a pillar can invalidate tracking without invalidating the committed bite.
                proposedFacing=facing;proposedAim=aim;next=motion(nextAge,facing,aim,ground);
                legal=NagaTerrain.step(naga,poses,next,stepLimit,ground);
            }
            if (legal) {
                Vec3 beforeWithdrawal = recoveryOffset;
                if (action.bite() && age >= action.lastActiveTick() && rivalDuel(target))
                    next = withdrawBite(next, target, ground, stepLimit);
                facing = proposedFacing; aim=proposedAim; poses = next;
                if(hurry&&nextAge>age+1)tactics.hurry(action);
                age = nextAge;
                if(!stanceMotion)anchor = actionRoot.add(NagaRig.rotate(NagaSourceMotion.frame(action, age).root().scale(rootScale), facing))
                        .add(recoveryOffset);
                else anchor = anchor.add(recoveryOffset.subtract(beforeWithdrawal));
                jaw = NagaSourceMotion.jaw(action, age);
                if (!reaction) {
                    events();
                    if (action.active(age)) hitTargets();
                }
            } else if (reaction) {
                // An obstacle may block the recoil too: settle in place, close all contacts, then resume.
                failedMotion = true; age = nextAge; jaw += (5 - jaw) * .2;
            } else { cancel(); }
            if (age >= action.duration) finish();
        } else {
            idleAge++;
            if(!extendedStance){
                var ground=surface();
                var idle=NagaRig.idle(anchor,facing,count(),idleAge,ground);
                if(!idle.isEmpty()){
                    var next=NagaRig.blend(poses,idle,.16,ground);
                    if(NagaTerrain.step(naga,poses,next,2,ground))poses=next;
                }
            }
            jaw = NagaSourceMotion.jaw(NagaAction.IDLE, idleAge);
        }
        fan=NagaTailFan.step(fan,action,age);
        var head = poses.get(0).center();
        double ground=NagaTerrain.floor(naga,head.x,head.z,naga.getY());
        naga.setPos(head.x,subterranean()?air.groundY():Double.isFinite(ground)?ground:naga.getY(),head.z);
        if(!subterranean()&&anchor!=null){
            double floor=NagaTerrain.floor(naga,anchor.x,anchor.z,anchor.y);
            if(Double.isFinite(floor))anchor=new Vec3(anchor.x,floor,anchor.z);
        }
        naga.setYRot(facing); naga.yBodyRot = naga.yHeadRot = facing;
        lastRoot = naga.position(); applyBody(); NagaNetwork.sync(naga);
    }
    private void initializeClearSpawnPose(NagaRig.Surface ground) {
        Vec3 headLocal = NagaSourceMotion.idle(0).points().get(0).multiply(1, 0, 1);
        float initialYaw = facing;
        // Try rotating the starting coil cleanly before falling back to a narrow lane stance or trimming foliage.
        for (int i = 1; i < 8; i++) {
            float candidateYaw = Mth.wrapDegrees(initialYaw + i * 45F);
            Vec3 candidateAnchor = naga.position().subtract(NagaRig.rotate(headLocal, candidateYaw));
            var candidate = NagaRig.idle(candidateAnchor, candidateYaw, count(), 0, ground);
            if (NagaTerrain.clear(naga, candidate, true, ground)) {
                facing = candidateYaw;
                anchor = candidateAnchor;
                poses = candidate;
                return;
            }
        }
        for (int i = 0; i < 8; i++) {
            float candidateYaw = Mth.wrapDegrees(initialYaw + i * 45F);
            Vec3 candidateAnchor = naga.position().subtract(NagaRig.rotate(headLocal, candidateYaw));
            var candidate = NagaRig.idle(candidateAnchor, candidateYaw, count(), 0, ground);
            if (candidate.isEmpty()) continue;
            var leavesOnly = NagaTerrain.blockingLeavesOnly(naga, candidate);
            if (leavesOnly != null && !leavesOnly.isEmpty() && shredLeaves(leavesOnly) > 0) {
                var refreshed = surface();
                var retried = NagaRig.idle(candidateAnchor, candidateYaw, count(), 0, refreshed);
                if (NagaTerrain.clear(naga, retried, true, refreshed)) {
                    facing = candidateYaw;
                    anchor = candidateAnchor;
                    poses = retried;
                    return;
                }
            }
        }
        double floor = ground.height(naga.getX(), naga.getZ());
        if (Double.isFinite(floor)) {
            for (int i = 0; i < 8; i++) {
                float candidateYaw = Mth.wrapDegrees(initialYaw + i * 45F);
                Vec3 candidateAnchor = new Vec3(naga.getX(), floor, naga.getZ())
                        .subtract(NagaRig.rotate(headLocal, candidateYaw));
                var narrow = NagaEmergence.plan(naga, candidateAnchor, candidateYaw, floor, count(), false);
                if (narrow != null && NagaTerrain.clear(naga, narrow.settled(), true, ground)) {
                    facing = candidateYaw;
                    anchor = candidateAnchor;
                    poses = narrow.settled();
                    extendedStance = true;
                    return;
                }
            }
        }
    }
    private boolean canTrackTrajectory(int startAge, float candidateFacing, Vec3 candidateAim,
                                       NagaRig.Surface ground, boolean canBreak) {
        for (int t = startAge; t <= action.duration; ) {
            if (!trackFrameClear(t, candidateFacing, candidateAim, ground, canBreak)) return false;
            t += action.active(t) || action.active(t + 1) ? 1 : 2;
        }
        return trackFrameClear(action.duration, candidateFacing, candidateAim, ground, canBreak);
    }
    private boolean trackFrameClear(int tick, float candidateFacing, Vec3 candidateAim,
                                    NagaRig.Surface ground, boolean canBreak) {
        var frame = motion(tick, candidateFacing, candidateAim, ground);
        if (NagaTerrain.clear(naga, frame, true, ground)) return true;
        if (canBreak && !frame.isEmpty()) {
            var leaves = NagaTerrain.blockingLeavesOnly(naga, frame);
            return leaves != null && !leaves.isEmpty();
        }
        return false;
    }
    private List<PartPose> motion(int tick,float heading,Vec3 look,NagaRig.Surface ground) {
        var frame = stanceMotion ? NagaRig.stanceAction(stance,action,tick,heading,ground,look,rootScale,stanceRearWeight)
                : NagaRig.action(stance,action,tick,heading,actionRoot,rootScale,ground,look);
        return recoveryOffset.equals(Vec3.ZERO) ? frame : shiftRecovery(frame, recoveryOffset, ground);
    }
    private List<PartPose> withdrawBite(List<PartPose> frame, LivingEntity target, NagaRig.Surface ground, double stepLimit) {
        Vec3 head = frame.get(0).center();
        Vec3 away = head.subtract(target.position()).multiply(1, 0, 1).normalize();
        if (away.lengthSqr() < .5 || NagaTactics.exitGap(head, target.getBoundingBox()) > 6.5
                || recoveryOffset.horizontalDistanceSqr() >= 6 * 6) return frame;
        Vec3 side = new Vec3(-away.z, 0, away.x);
        int preferred = recoveryOffset.dot(side) > 0 ? 1 : recoveryOffset.dot(side) < 0 ? -1 : flankSide;
        for (double steer : new double[]{preferred, -preferred, 0}) {
            Vec3 shift = away.scale(.22).add(side.scale(steer * .28));
            var moved = shiftRecovery(frame, shift, ground);
            if (NagaTerrain.step(naga, poses, moved, Math.min(3.2, stepLimit), ground)) {
                recoveryOffset = recoveryOffset.add(shift);
                rivalRecoverySteps++;
                return moved;
            }
        }
        return frame;
    }
    private static List<PartPose> shiftRecovery(List<PartPose> frame, Vec3 shift, NagaRig.Surface ground) {
        if (frame.isEmpty()) return frame;
        var points = new ArrayList<Vec3>(frame.size());
        for (var part : frame) {
            Vec3 from = part.center(), to = from.add(shift);
            double oldFloor = ground.height(from.x, from.z), floor = ground.height(to.x, to.z);
            if (!Double.isFinite(oldFloor) || !Double.isFinite(floor)) return List.of();
            points.add(to.add(0, floor - oldFloor, 0));
        }
        return NagaRig.fit(points, NagaRig.direction(frame.get(0)), ground);
    }
    private void finish() {
        switch(action){
            case BITE, DOUBLE_BITE, CHARGE, TAIL -> emptyAttacks=foundOpening?0:Math.min(2,emptyAttacks+1);
            default -> { }
        }
        if(action==NagaAction.TAIL){observe();return;}
        if(action.turning()){
            anchor=actionRoot.add(NagaRig.rotate(NagaSourceMotion.endOffset(action),facing));
            facing=Mth.wrapDegrees(facing+NagaSourceMotion.endYaw(action));
            enterIdle(0);
            extendedStance=false;return;
        }
        if (action == NagaAction.SCATTER) resonanceChain = 1;
        if (action == NagaAction.RESONATE) resonanceChain = 0;
        int recoveryTicks = damageReaction ? 0 : tactics.recovery(action, reaction);
        if(!stanceMotion&&!failedMotion)extendedStance=false;
        enterIdle(recoveryTicks);
    }
    private void observe(){
        crawl=null;crawlWaypoint=null;extendedStance=true;
        facing=poses.get(0).yaw();
        anchor=headGround().subtract(NagaRig.rotate(NagaSourceMotion.idle(0).points().get(0).multiply(1,0,1),facing));
        stance=poses;actionRoot=anchor;
        enterAction(NagaAction.OBSERVE);
        stopMovement();
    }
    private void transitionAir(NagaAction next){
        stance=poses;
        enterAction(next);
    }
    private void startEmergence(boolean land){
        air.emerge(land);
        enterRecoveredExit();
    }
    private void startRefuge(){
        exitRetry=0;
        poses=air.exit().entryPose(NagaTerrain.surface(naga,air.exit().floor()));
        previous=poses;
        air.warnExit();
        transitionAir(NagaAction.REFUGE);
    }
    private void startFlight(){
        var path=air.path();
        poses=path.body(path.progress(0),count());previous=poses;
        aim=path.start();retreatingFromFlight=false;
        transitionAir(NagaAction.AIR_HUNT);
    }
    private LivingEntity ambushQuarry(){
        if(naga.level() instanceof ServerLevel level && level.getEntity(ambushTarget) instanceof LivingEntity target
                && validTarget(target))return target;
        return null;
    }
    private void tickAir(){
        if (rivalAmbush && !abortBurrow && !rivalDuel(ambushQuarry())) {
            // Retrace before eruption, or finish the already exposed arc without contacts.
            abortBurrow = true;
            air.release(true);
        }
        if(action==NagaAction.REFUGE){
            if(age<action.duration){age++;return;}
            if(exitRetry>0){exitRetry--;return;}
            exitRetry=11;
            var target = ambushQuarry();
            if(air.exitFits()){
                if(!refugeEvaded&&air.exitPressured(target)){
                    refugeEvaded=true;
                    if(air.chooseRefuge(target,air.soilLanding(),true)){startRefuge();return;}
                }
                enterRecoveredExit();return;
            }
            if(refugeAttempts<2){
                refugeAttempts++;
                if(air.chooseRefuge(target,air.soilLanding(),false)){startRefuge();return;}
            }
            if(air.recoverExit())enterRecoveredExit();
            return;
        }
        if(action==NagaAction.RETRACT_EXIT){
            tickExitRetraction();return;
        }
        age++;
        if(action==NagaAction.BURROW){
            if(pressureDive!=null){
                tickPressureDive();
                return;
            }
            poses=NagaRig.subterranean(stance,action,age,facing,actionRoot,surface());
            jaw=NagaSourceMotion.jaw(action,Math.min(age,NagaSourceMotion.sourceEnd(action)));
            if(age%5==0&&age<65&&naga.level() instanceof ServerLevel level){
                Vec3 p=poses.get(0).center();
                level.sendParticles(ParticleTypes.CLOUD,p.x,naga.getY()+.15,p.z,12,1.5,.1,1.5,.04);
            }
            if(age>=action.duration){
                if(abortBurrow){startEmergence(false);return;}
                if(burrowRelocation){
                    startEmergence(true);return;
                }
                var target=naga.getTarget();
                if(!validTarget(target)||!air.refreshFlight(target)){
                    startEmergence(false);return;
                }
                startFlight();
            }
        }else if(action==NagaAction.SUBMERGED){
            var target=ambushQuarry();
            if(abortBurrow||target==null||age>=action.duration){startEmergence(false);return;}
            if(age>=36&&age%6==0&&air.prepareAmbush(target,age))startFlight();
        }else if(action==NagaAction.AIR_HUNT){
            tickFlight();
        }else if(action==NagaAction.EMERGE){
            var exit=air.exit();
            var ground=NagaTerrain.surface(naga,exit.floor());
            if(retreatingFromExit){
                age=Math.max(0,age-2);
                poses=exit.pose(stance,age,ground);
                if(age==0){
                    if(exitRetry>0){exitRetry--;return;}
                    exitRetry=11;
                    if(air.recoverExit())enterRecoveredExit();
                }
                return;
            }
            var next=exit.pose(stance,age,ground);
            if(!NagaTerrain.exitStep(naga,poses,next,exit.floor())
                    ||age==action.duration&&!NagaTerrain.clear(naga,next,true,ground)){
                age--;
                retreatingFromExit=true;
                return;
            }
            poses=next;
            if(air.quickExit()&&age>NagaEmergence.ENTRY&&age<action.duration){
                var faster=exit.pose(stance,age+1,ground);
                boolean smooth=true;
                for(int i=0;i<faster.size();i++)
                    if(previous.get(i).center().distanceToSqr(faster.get(i).center())>2.2*2.2){smooth=false;break;}
                if(smooth&&NagaTerrain.exitStep(naga,next,faster,exit.floor())
                        &&NagaTerrain.exitStep(naga,previous,faster,exit.floor())
                        &&(age+1<action.duration||NagaTerrain.clear(naga,faster,true,ground))){
                    poses=faster;age++;
                }
            }
            jaw=NagaSourceMotion.jaw(action,age);
            if (mayRetractExit(exit, ground)) return;
            if(age%8==0&&age<60&&naga.level() instanceof ServerLevel level){
                Vec3 p=poses.get(0).center();
                level.sendParticles(ParticleTypes.CLOUD,p.x,naga.getY()+.2,p.z,8,1,.1,1,.03);
            }
            if(age>=action.duration){
                anchor=exit.root();
                facing=exit.yaw();
                extendedStance=true;
                boolean countered=air.countered();endAirSequence();
                if(countered){begin(NagaAction.STAGGER,facing,0,true);recovering=true;stopping=true;}
                else enterIdle(0);
            }
        }
    }
    private boolean mayRetractExit(NagaEmergence exit, NagaRig.Surface ground) {
        var head=poses.get(0);
        if (exitRevealAge < 0 && NagaDimensions.box(head,0,false).boundsMax().y > exit.floor()+.025)
            exitRevealAge=age;
        if (exitRevealAge<0 || age-exitRevealAge>18 || !enraged || repeatEruption || abortBurrow
                || count()<6 || ambushTarget==null || air.countered() || !air.impactResolved()
                || !air.pressuresEmergingHead(ambushQuarry(),head) || !exit.canRetract(naga,stance,poses,age,ground)) return false;
        repeatEruption=true;
        retractFrom=age;
        // Retraction reuses the exit's original stance, rather than capturing the current pose.
        enterAction(NagaAction.RETRACT_EXIT);
        naga.playSound(SoundEvents.WARDEN_DIG,1.5F,.8F);
        return true;
    }

    private void tickExitRetraction(){
        var exit=air.exit();
        var ground=NagaTerrain.surface(naga,exit.floor());
        int frame=Math.max(0,retractFrom-age-1);
        var next=exit.pose(stance,frame,ground);
        if(!exit.retractStep(naga,poses,next)){
            // A new block can invalidate the backwards path. Resume the same exit, not a different pose.
            enterAction(NagaAction.EMERGE, frame+1);
            return;
        }
        poses=next;age++;
        jaw=NagaSourceMotion.jaw(NagaAction.EMERGE,frame);
        if(age%4==0&&naga.level() instanceof ServerLevel level){
            var head=poses.get(0).center();
            level.sendParticles(ParticleTypes.CLOUD,head.x,exit.floor()+.12,head.z,8,.9,.08,.9,.03);
        }
        if(!NagaTerrain.buried(poses,exit.floor()))return;
        var target=ambushQuarry();
        if(!abortBurrow&&!air.countered()&&target!=null&&air.prepareRepeat(target))startFlight();
        else enterAction(NagaAction.EMERGE, frame);
    }

    private void enterRecoveredExit(){
        var exit=air.exit();
        facing=exit.yaw();
        poses=exit.entryPose(NagaTerrain.surface(naga,exit.floor()));previous=poses;
        retreatingFromExit=false;exitRevealAge=-1;
        transitionAir(NagaAction.EMERGE);
    }
    private void tickPressureDive(){
        int nextAge=retreatingFromDive?Math.max(0,age-2):age;
        var next=pressureDive.pose(nextAge);
        if(next.size()>count()+1)next=next.subList(0,count()+1);
        if(!retreatingFromDive&&(abortBurrow||ambushQuarry()==null||!NagaTerrain.exitStep(naga,poses,next,air.groundY()))){
            age--;retreatingFromDive=true;return;
        }
        poses=next;age=nextAge;
        jaw=NagaSourceMotion.jaw(NagaAction.BURROW,age);
        if(retreatingFromDive){
            if(age==0){
                endAirSequence();extendedStance=true;
                enterIdle(0);
            }
            return;
        }
        if(age%5==0&&age<50&&naga.level() instanceof ServerLevel level){
            Vec3 p=poses.get(0).center();
            level.sendParticles(ParticleTypes.CLOUD,p.x,air.groundY()+.15,p.z,12,1.5,.1,1.5,.04);
        }
        if(pressureDive.complete(age)){
            pressureDive=null;
            transitionAir(NagaAction.SUBMERGED);
        }
    }
    private void tickFlight(){
        var path=retreatingFromFlight||ambushTarget!=null?air.path():air.steer(age);
        if(retreatingFromFlight){
            age=Math.max(0,age-2);
            poses=path.body(path.progress(age),count());
            if(age==0)startEmergence(false);
            return;
        }
        var next=path.body(path.progress(age),count());
        if((ambushTarget!=null&&age<NagaAction.ERUPTION_WARNING&&(abortBurrow||ambushQuarry()==null))
                ||!air.flightStep(poses,next)){
            age--;retreatingFromFlight=true;
            air.counter();
            return;
        }
        poses=next;
        jaw=air.countered()?8:65;
        if (!rivalAmbush || !abortBurrow) air.tick(age,previous,poses);
        if(age>=action.duration){
            refugeAttempts=exitRetry=0;refugeEvaded=false;
            if(ambushTarget!=null&&air.shouldSeekRefuge()&&air.fullyBuried(poses)
                    &&air.chooseRefuge(ambushQuarry(),air.soilLanding(),false))startRefuge();
            else startEmergence(true);
        }
    }
    private void abortAir(){
        air.release(true);
        if(action==NagaAction.AIR_HUNT){air.counter();return;}
        // Dive below the surface before returning through the original footprint.
        if(action==NagaAction.BURROW||action==NagaAction.RETRACT_EXIT||hidden())abortBurrow=true;
    }
    private void events() {
        if (action == NagaAction.ROAR) roar();
        if (action == NagaAction.SCATTER && hasTailFan() && age == action.eventTick() && naga.level() instanceof ServerLevel level) {
            scaleBreaks = 0;
            Vec3 tail = poses.get(count()).center();
            Vec3 fromBoss = aim.subtract(anchor).multiply(1,0,1).normalize();
            Vec3 across = new Vec3(fromBoss.z,0,-fromBoss.x);
            // A crescent leaves an obvious escape route towards the boss: pressure, not a sealed cage.
            for (int i = -2; i <= 2; i++) {
                ResonantScale scale = NagaEntities.SCALE.get().create(level);
                scale.setOwner(naga); scale.setPos(tail);
                Vec3 landing = aim.add(across.scale(i * 2.8)).add(fromBoss.scale(1.5 - Math.abs(i) * .4));
                scale.launch(landing); level.addFreshEntity(scale); scales.add(scale);
            }
        }
        if (action == NagaAction.RESONATE && age == action.eventTick()) {
            if (scaleBreaks >= 2) {
                naga.playSound(SoundEvents.GLASS_BREAK, 2, .6F);
                resonanceChain = 0; scaleBreaks = 0;
                stagger(); return;
            }
            int delay = 16;
            for (var scale : scales) if (scale.readyForResonance()) { scale.arm(delay, sequence); delay += 3; }
            naga.playSound(SoundEvents.WARDEN_SONIC_CHARGE, 1.5F, 1.5F);
        }
        if (action.active(age) && !action.active(age - 1)) naga.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, .65F);
        if (action == NagaAction.CHARGE && age < action.activeStart && age % 6 == 0 && naga.level() instanceof ServerLevel level) {
            Vec3 direction = NagaRig.forward(facing);
            for (int i = 1; i <= 5; i++) {
                Vec3 p = headGround().add(direction.scale(i * 3));
                level.sendParticles(ParticleTypes.CLOUD, p.x, p.y + .12, p.z, 2, .3, .03, .3, .005);
            }
        }
    }
    public void scaleBroken() { scaleBreaks++; }
    private void roar() {
        if (!(naga.level() instanceof ServerLevel level)) return;
        int release = NagaAction.ROAR.eventTick();
        Vec3 mouth = NagaRoar.mouth(poses.get(0));
        if (age < release && age % 4 == 0) level.sendParticles(ParticleTypes.ENCHANT, mouth.x,mouth.y,mouth.z,5,.6,.35,.6,.15);
        if (age == release) {
            roarOrigin = mouth;
            double floor = NagaTerrain.floor(naga, mouth.x, mouth.z, naga.getY());
            // Keep the visual at the mouth, but let the hit ring reach targets on the ground.
            roarHitOrigin = new Vec3(mouth.x, Math.abs(floor - naga.getY()) <= 3 ? floor + 1.6 : naga.getY() + 1.6, mouth.z);
            naga.playSound(SoundEvents.RAVAGER_ROAR,3,enraged ? .65F : .8F);
            naga.playSound(SoundEvents.ENDER_DRAGON_GROWL,1.2F,.65F);
        }
        if (age <= release || age > release + NagaRoar.WAVE_TICKS) return;
        double radius = NagaRoar.radius(age), before = NagaRoar.radius(age - 1);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, NagaRoar.bounds(roarHitOrigin, radius + .025))) {
            if (!validTarget(victim) || naga.isAlliedTo(victim) || contacts.contains(victim.getUUID())
                    || !NagaRoar.crosses(roarHitOrigin,victim.getBoundingBox(),before,radius) || !visible(roarHitOrigin,victim)) continue;
            contacts.add(victim.getUUID());
            var result = hit(NagaHit.Kind.ROAR, victim, roarHitOrigin, enraged ? 20 : 12, false);
            if (result.outcome() == NagaHit.Outcome.SHIELD) {
                Vec3 spark = victim.getEyePosition().add(victim.getViewVector(1).scale(.6));
                level.sendParticles(ParticleTypes.CRIT,spark.x,spark.y,spark.z,8,.25,.25,.25,.08);
            } else if (result.landed() && victim.isAlive()) {
                victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,NagaRoar.WEAKNESS_TICKS,0,false,true));
                Vec3 push = roarHitOrigin.subtract(victim.position()); victim.knockback(.35,push.x,push.z); victim.hurtMarked = true;
            }
        }
        double height = roarOrigin.y - naga.getY();
        if (age % 2 == 0 && radius > Math.abs(height)) for (int i = 0; i < 24; i++) {
            double r = Math.sqrt(radius * radius - height * height), angle = i * Math.PI / 12;
            double x = roarOrigin.x + Math.cos(angle) * r, z = roarOrigin.z + Math.sin(angle) * r;
            double floor = NagaTerrain.floor(naga,x,z,naga.getY());
            if (Double.isFinite(floor)) level.sendParticles(ParticleTypes.CLOUD,x,floor+.15,z,1,.1,.06,.1,.02);
        }
    }
    private void hitTargets() {
        if (previous.size() != poses.size() || reaction) return;
        if (strikeId != action.strike(age)) { contacts.clear(); strikeId = action.strike(age); biteHealing = 0; }
        int first = action == NagaAction.TAIL ? Math.max(8,count()-3) : 0, end = action == NagaAction.TAIL ? count() : 0;
        for (int part = first; part <= end; part++) {
            AABB area = bounds(NagaDimensions.box(previous.get(part),part,true))
                    .minmax(bounds(NagaDimensions.box(poses.get(part),part,true))).inflate(.25);
            for (LivingEntity victim : naga.level().getEntitiesOfClass(LivingEntity.class,area)) {
                if (!validTarget(victim) || naga.isAlliedTo(victim) || contacts.contains(victim.getUUID())) continue;
                int samples = sweepSamples(previous.get(part),poses.get(part));
                for (int s = 0; s <= samples; s++) {
                    PartPose p = interpolatePart(previous.get(part),poses.get(part),s/(double)samples,part);
                    if (NagaDimensions.box(p,part,true).intersects(axisBox(victim.getBoundingBox())) && visible(p.center(),victim)) {
                        contacts.add(victim.getUUID());
                        Vec3 push = action == NagaAction.TAIL ? NagaTailImpact.direction(
                                poses.get(part).center().subtract(previous.get(part).center()), p.center(), victim.position()) : Vec3.ZERO;
                        strike(victim,p.center(),action.damage,push);
                        break;
                    }
                }
                if (reaction) return;
            }
        }
    }
    private void grazeBody(){
        if(previous.size()!=poses.size())return;
        long now=naga.level().getGameTime();
        if(now%20==0)bodyContacts.values().removeIf(expiry->expiry<=now);
        for(int part=1;part<poses.size();part++){
            PartPose from=previous.get(part),to=poses.get(part);
            if(from.center().subtract(to.center()).horizontalDistanceSqr()<.01)continue;
            AABB area=bounds(NagaDimensions.box(from,part,false)).minmax(bounds(NagaDimensions.box(to,part,false)));
            for(var victim:naga.level().getEntitiesOfClass(LivingEntity.class,area)){
                UUID id=victim.getUUID();
                if(!validTarget(victim)||naga.isAlliedTo(victim)||bodyContacts.getOrDefault(id,Long.MIN_VALUE)>now)continue;
                var targetBox=axisBox(victim.getBoundingBox());
                for(double sample:new double[]{0,.5,1}){
                    var pose=interpolatePart(from,to,sample,part);
                    if(!NagaDimensions.box(pose,part,false).intersects(targetBox)||!visible(pose.center(),victim))continue;
                    bodyContacts.put(id,now+12);
                    var grazeResult = hit(NagaHit.Kind.GRAZE, victim, pose.center(), enraged ? 6 : 4, false);
                    if (grazeResult.landed() && victim.isAlive()) {
                        Vec3 push = pose.center().subtract(victim.position());
                        victim.knockback(.28, push.x, push.z);
                        victim.hurtMarked = true;
                    }
                    break;
                }
            }
        }
    }
    private static int sweepSamples(PartPose from,PartPose to) {
        return Math.max(4,(int)Math.ceil(from.center().distanceTo(to.center())/.25));
    }
    boolean visible(Vec3 from, LivingEntity victim) {
        return visible(from,victim.getBoundingBox().getCenter());
    }
    private boolean visibleThroughFoliage(Vec3 from, LivingEntity victim) {
        return visibleThroughFoliage(from, victim.getBoundingBox().getCenter());
    }
    private boolean visibleThroughFoliage(Vec3 from, Vec3 to) {
        if (visible(from, to)) return true;
        if (!ForgeEventFactory.getMobGriefingEvent(naga.level(), naga)) return false;
        Vec3 cursor = from;
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 1e-4) return true;
        Vec3 step = delta.scale(1.0 / length);
        for (int hops = 0; hops < 6; hops++) {
            var hit = naga.level().clip(new ClipContext(cursor, to,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, naga));
            if (hit.getType() == HitResult.Type.MISS) return true;
            if (!NagaTerrain.breakableLeaf(naga, hit.getBlockPos())) return false;
            cursor = hit.getLocation().add(step.scale(0.35));
            if (cursor.subtract(from).dot(step) >= length - 0.1) return true;
        }
        return false;
    }
    private boolean visible(Vec3 from,Vec3 to) {
        return naga.level().clip(new ClipContext(from,to,
                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,naga)).getType() == HitResult.Type.MISS;
    }
    private static boolean facesSource(LivingEntity victim, Vec3 source) {
        return sourceBearing(victim, source) > 0;
    }
    private static double sourceBearing(LivingEntity victim, Vec3 source) {
        Vec3 direction = source.subtract(victim.position()).multiply(1,0,1).normalize();
        return victim.getViewVector(1).multiply(1,0,1).normalize().dot(direction);
    }
    boolean block(LivingEntity victim, Vec3 source) {
        return block(victim, damageSource(source, false));
    }
    private boolean block(LivingEntity victim, DamageSource source) {
        if (!victim.isDamageSourceBlocked(source)) return false;
        victim.playSound(SoundEvents.SHIELD_BLOCK,1,1); return true;
    }
    private DamageSource damageSource(Vec3 from, boolean grab) {
        var type = grab ? naga.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(HitTypes.GRAB)
                : naga.damageSources().mobAttack(naga).typeHolder();
        return new DamageSource(type, naga, naga, from);
    }
    boolean guardCapture(LivingEntity victim, Vec3 from) {
        var source = damageSource(from, true);
        if (!block(victim, source)) return false;
        if (hitObserver != null) hitObserver.accept(NagaHit.shield(NagaHit.Kind.ESCAPE, victim, source, 0));
        return true;
    }
    NagaHit hit(NagaHit.Kind kind, LivingEntity victim, Vec3 from, float amount, boolean grab) {
        var source = damageSource(from, grab);
        boolean rival = rivalDuel(victim);
        double bearing = rival ? sourceBearing(victim, from) : 0;
        boolean cooling = victim.invulnerableTime > 10 && !source.is(DamageTypeTags.BYPASSES_COOLDOWN);
        var result = block(victim, source) ? NagaHit.shield(kind, victim, source, amount) : NagaHit.hurt(kind, victim, source, amount);
        if (rival) rivalRead.contact(action, kind, result.outcome(), bearing, cooling, naga.level().getGameTime());
        if (hitObserver != null) hitObserver.accept(result);
        if (result.landed() && victim.isAlive()) {
            int stagger = switch (kind) {
                case SLAM -> 22;
                case ROAR -> NagaRoar.FLINCH_TICKS;
                case STRIKE -> action == NagaAction.CHARGE ? 18 : 0;
                default -> 0;
            };
            if (stagger > 0) unbalance(victim, stagger);
        }
        return result;
    }
    private void strike(LivingEntity victim, Vec3 source, float damage, Vec3 push) {
        var move = action;
        float scaledDamage = enraged ? damage * 1.25F : damage;
        var result = hit(NagaHit.Kind.STRIKE, victim, source, scaledDamage, false);
        if (result.landed()) {
            if (move == NagaAction.TAIL && victim.isAlive()) NagaTailImpact.launch(naga, victim, push);
            if (move.bite() && naga.isAlive() && !dismembered && result.healthLost() > 0 && naga.getHealth() < naga.getMaxHealth()) {
                float cap = enraged ? 12 : 8;
                float amount = Math.min(cap - biteHealing, result.healthLost() * .4F);
                if (amount > 0) {
                    biteHealing += amount;
                    naga.heal(amount);
                }
            }
        }
        if (victim == naga.getTarget()) {
            if (result.landed()) { foundOpening = true; tactics.resetRebuff(); }
            else if (result.outcome() == NagaHit.Outcome.REFUSED) tactics.rebuff(action, age);
        }
        if (result.outcome() == NagaHit.Outcome.SHIELD
                && (action == NagaAction.BITE || action == NagaAction.DOUBLE_BITE || action == NagaAction.CHARGE)) stagger();
    }
    public void scaleHit(LivingEntity victim, Vec3 source, int burst) {
        if (validTarget(victim) && !naga.isAlliedTo(victim) && visible(source,victim)
                && scaleContacts.add(burst+":"+victim.getUUID())) hit(NagaHit.Kind.SCALE, victim, source, enraged ? 10 : 4, false);
    }
    public boolean hurtPart(DamageSource source, float amount, int index) {
        if (!(naga.level() instanceof ServerLevel level)||dismembered||hidden()||index<0||index>=count()||amount<=0||!Float.isFinite(amount))return false;
        if(subterranean()&&!partExposed(index+1))return false;
        long now=level.getGameTime();
        if(sectionHits[index]>now)return false;
        var original=poses;
        float[] oldDamage=tail.damageSnapshot();int oldCount=count();
        float before = naga.getHealth(); bodyDamage = true; boolean hurt;
        // Local structural damage is expensive; transfer only a small share to boss health.
        try { hurt = naga.hurt(source,amount*.08F); } finally { bodyDamage = false; }
        if(!hurt)return false;
        if(dismembered)return true;
        if(source.getEntity() instanceof ServerPlayer player)NagaRemnantLedger.get(level).credit(naga.getUUID(),player.getUUID());
        sectionHits[index]=now+10;
        var difficulty=level.getDifficulty();
        if(tail.hurt(index,Math.max(0,before-naga.getHealth())/.08F,difficulty)&&naga.isAlive()&&original.size()>index+1){
            int oldLast=original.size()-1,destroyed=index+1;
            if(index>=10){
                if(destroyed<oldLast){
                    var fragment=NagaRemnant.spawn(level,naga.getUUID(),destroyed+1,oldLast,
                            original.subList(destroyed+1,original.size()),true,false,Math.max(24,naga.getMaxHealth()*.18F));
                    if(fragment==null){tail.restore(oldCount,oldDamage);return true;}
                    fragment.inheritBodyDamage(oldDamage);
                }
                NagaSeverEffects.burst(level,original.get(destroyed).center());
                NagaLoot.dropForPart(level,original.get(destroyed).center(),destroyed,source);
                poses=List.copyOf(original.subList(0,index+1));previous=poses;stagger();applyBody();
            }else{
                float reserve=Math.max(naga.getHealth(),naga.getMaxHealth()*.75F);
                var front=NagaRemnant.spawn(level,naga.getUUID(),0,index,original.subList(0,index+1),false,true,
                        reserve*(index+1)/oldLast);
                var rear=destroyed<oldLast?NagaRemnant.spawn(level,naga.getUUID(),destroyed+1,oldLast,original.subList(destroyed+1,original.size()),true,false,reserve*(oldLast-destroyed)/oldLast):null;
                if(front==null||destroyed<oldLast&&rear==null){
                    for(var fragment:new NagaRemnant[]{front,rear})if(fragment!=null){NagaRemnantLedger.get(level).remove(naga.getUUID(),fragment.getUUID());fragment.discard();}
                    tail.restore(oldCount,oldDamage);return true;
                }
                front.inheritBodyDamage(oldDamage);
                if(rear!=null)rear.inheritBodyDamage(oldDamage);
                NagaSeverEffects.burst(level,original.get(destroyed).center());
                NagaLoot.dropForPart(level,original.get(destroyed).center(),destroyed,source);
                poses=List.copyOf(original.subList(0,index+1));previous=poses;enterDismembered();
            }
        }
        return hurt;
    }
    private void enterDismembered(){
        cleanUp();dismembered=true;fan=0;
        naga.setInvisible(true);naga.setHealth(1);naga.setTarget(null);stopMovement();
        if(naga.level() instanceof ServerLevel level)completionMaximum=Math.max(1,NagaRemnantLedger.get(level).maximum(naga.getUUID()));
        applyBody();if(hasPose())NagaNetwork.sync(naga);
    }
    /** Called before TF's death side effects, so courtyard completion and loot remain deferred. */
    public boolean deferDeath(DamageSource source){
        if(completingEncounter||!(naga.level() instanceof ServerLevel level)||NagaRemnantLedger.get(level).remaining(naga.getUUID())==0)return false;
        if(source.getEntity() instanceof ServerPlayer p)NagaRemnantLedger.get(level).credit(naga.getUUID(),p.getUUID());
        dropIntactParts(level,source);
        enterDismembered();return true;
    }
    /** Drops the still-attached sections when the boss dies without being cut apart. */
    public void dropIntactParts(ServerLevel level,DamageSource source){
        if(dismembered)return;
        int looting=NagaLoot.looting(source);
        if(poses.isEmpty()){
            for(int part=0;part<=count();part++)NagaLoot.dropForPart(level,naga.position(),part,looting);
            return;
        }
        for(int part=0;part<poses.size();part++)NagaLoot.dropForPart(level,poses.get(part).center(),part,looting);
    }
    private void tickRemnants(){
        stopMovement();naga.setTarget(null);naga.setInvisible(true);
        if(!(naga.level() instanceof ServerLevel level))return;
        var ledger=NagaRemnantLedger.get(level);
        if(ledger.remaining(naga.getUUID())==0&&!completingEncounter){
            completingEncounter=true;ServerPlayer killer=null;
            for(UUID id:ledger.players(naga.getUUID())){
                var p=level.getServer().getPlayerList().getPlayer(id);
                if(p!=null){((NagaAccess)naga).twilightWonderland$creditPlayer(p);killer=p;}
            }
            naga.setHealth(0);naga.die(killer==null?naga.damageSources().genericKill():naga.damageSources().playerAttack(killer));
            ledger.finish(naga.getUUID());return;
        }
        if(!hasPose()){
            List<PartPose> hidden=new ArrayList<>();for(int i=0;i<=count();i++)hidden.add(new PartPose(naga.position(),0,0));
            poses=List.copyOf(hidden);previous=poses;
        }
        applyBody();NagaNetwork.sync(naga);
    }
    public void saveTail(CompoundTag tag) {
        tag.putBoolean("WonderlandNagaOpened",opened); tag.putBoolean("WonderlandNagaEnraged",enraged);
        tag.putBoolean("WonderlandNagaRageAnnounced",rageAnnounced); tag.putInt("WonderlandNagaSegments",count());
        ListTag damage = new ListTag(); for (float value : tail.damageSnapshot()) damage.add(FloatTag.valueOf(value));
        tag.put("WonderlandNagaDamage",damage);
        tag.putBoolean("WonderlandNagaDismembered",dismembered);tag.putFloat("WonderlandNagaRemnantMaximum",completionMaximum);
        air.savePhysics(tag);
    }
    public void loadTail(CompoundTag tag) {
        resetMotion();
        air.restorePhysics(tag);
        opened = tag.getBoolean("WonderlandNagaOpened"); enraged = tag.getBoolean("WonderlandNagaEnraged");
        rageAnnounced = tag.getBoolean("WonderlandNagaRageAnnounced");
        dismembered=tag.getBoolean("WonderlandNagaDismembered");completionMaximum=Math.max(1,tag.getFloat("WonderlandNagaRemnantMaximum"));
        if (!tag.contains("WonderlandNagaSegments") && tag.contains("TwilightWonderlandTail")) {
            CompoundTag legacy = tag.getCompound("TwilightWonderlandTail");
            tag.putInt("WonderlandNagaSegments",legacy.contains("Count") ? legacy.getInt("Count") : 12);
            tag.put("WonderlandNagaDamage",legacy.getList("Damage",5).copy());
        }
        if (tag.contains("WonderlandNagaSegments")) {
            ListTag data = tag.getList("WonderlandNagaDamage",5);
            float[] damage = new float[Math.min(12,data.size())];
            for (int i = 0; i < damage.length; i++) damage[i] = data.getFloat(i);
            tail.restore(tag.getInt("WonderlandNagaSegments"),damage);
        }
        lastRoot = null;
    }
    public boolean headExposed() { return !hidden() && (ambushTarget==null || !subterranean() || partExposed(0)); }
    private boolean partExposed(int part) {
        if(part>=poses.size())return false;
        var pose=poses.get(part);
        double floor=NagaTerrain.floor(naga,pose.center().x,pose.center().z,naga.getY());
        return Double.isFinite(floor)&&NagaDimensions.box(pose,part,false).boundsMax().y>floor+.025;
    }
    public Optional<Vec3> ray(int part, Vec3 from, Vec3 to) {
        if(dismembered||hidden()||part<0||part>=poses.size())return Optional.empty();
        if(subterranean()&&!partExposed(part))return Optional.empty();
        var t = NagaDimensions.box(poses.get(part),part,false).raycast(new Vector3d(from.x,from.y,from.z),new Vector3d(to.x,to.y,to.z));
        return t.isPresent() ? Optional.of(from.lerp(to,t.getAsDouble())) : Optional.empty();
    }
    public void receive(long tick, int sequence, NagaAction action, int age, int count, List<PartPose> poses,
                        boolean recovering, boolean enraged, Vec3 roarOrigin, double jaw,double fan,boolean dismembered) {
        if (presentation == null) presentation = new NagaPoseHistory();
        if (!presentation.receive(new NagaPoseHistory.Sample(tick, sequence, action, age, poses, jaw, fan), naga.tickCount)) return;
        this.sequence = sequence; this.action = action; this.age = age; this.poses = List.copyOf(poses);
        this.recovering = recovering; this.enraged = enraged; this.roarOrigin = roarOrigin; this.jaw = jaw;
        this.fan=fan;
        this.dismembered=dismembered;
        tail.restore(count,new float[12]); applyBody();
    }
    private void applyBody() {
        var parts = naga.getParts(); if (parts == null) return;
        for (int i = 0; i < parts.length; i++) if (parts[i] instanceof NagaSegment part) {
            if (dismembered||hidden()||i >= count() || i+1 >= poses.size()) { if (part.getBbWidth() > 0) part.deactivate(); continue; }
            var p = poses.get(i+1);
            part.setPos(p.center().x,p.center().y-NagaDimensions.height(i+1),p.center().z);
            if (part.getBbWidth() == 0) part.activate();
            part.setBoundingBox(bounds(NagaDimensions.box(p,i+1,false)));
        }
    }
    public void cleanUp() {
        resetMotion();
        for (var scale : scales) scale.discard();
        scales.clear();scaleContacts.clear();bodyContacts.clear();offBalance.clear();
        lastRoot = null;
    }
    public static AABB bounds(OrientedBox box) {
        Vector3d min = box.boundsMin(), max = box.boundsMax(); return new AABB(min.x,min.y,min.z,max.x,max.y,max.z);
    }
    private static OrientedBox axisBox(AABB box) {
        return OrientedBox.axisAligned(new Vector3d(box.minX,box.minY,box.minZ),new Vector3d(box.maxX,box.maxY,box.maxZ));
    }
}
