package dev.twilightwonderland.combat.naga;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import twilightforest.entity.boss.Naga;
import java.util.*;

/** Transient capture ownership. Every exit releases passengers; no persistent player flags. */
public final class NagaAirAttack {
    public static final float CAPTURE_DAMAGE=20, HOLD_DAMAGE=5;
    public static final int HOLD_INTERVAL=10;
    private static final int MAX_FLIGHT_PLANS = 24;
    private final Naga naga;
    private final NagaCombat combat;
    private record Capture(int nextDamage, Vec3 releaseFallback) {}
    private final Map<UUID,Capture> captured=new LinkedHashMap<>();
    private final Set<UUID> touched=new HashSet<>();
    private final Map<UUID,Integer> refusedContact=new HashMap<>();
    private NagaAirPath path;
    private boolean countered,releasing,slam,oldGravity,oldPhysics,ownsPhysics,refugeExit;
    private double groundY;
    private NagaEmergence arrival,departure,exit;
    private NagaEmergence.Tell exitWarning;
    private Vec3 lastRelocation, lastRefuge;
    private UUID tracked, quarry;
    private Vec3 lastTargetPosition, velocity=Vec3.ZERO;
    private long trackedAt=Long.MIN_VALUE;
    private int samples,steers,interceptTick, holdAttempts, holdHits;
    private String planStatus = "", contactResult = "none", slamResult = "none";
    public NagaAirAttack(Naga naga,NagaCombat combat){this.naga=naga;this.combat=combat;}
    public NagaAirPath path(){return path;}
    public boolean countered(){return countered;}
    public int capturedCount(){return captured.size();}
    public boolean releasing(){return releasing;}
    public double groundY(){return groundY;}
    NagaEmergence exit(){return exit;}
    boolean quickExit(){return refugeExit&&!countered;}
    public int steeringCount(){return steers;}
    public String planStatus(){return planStatus;}
    public String contactResult(){return contactResult;}
    public String slamResult(){return slamResult;}
    public int holdAttempts(){return holdAttempts;}
    public int holdHits(){return holdHits;}
    public Vec3 exitTell(){
        return exit==null?null:(exitWarning!=null?exitWarning:exit.tell(NagaTerrain.surface(naga,exit.floor()))).point();
    }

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
    boolean readsMotion(LivingEntity target) {
        return samples >= 3 && target.getUUID().equals(tracked) && naga.level().getGameTime() - trackedAt <= 2;
    }
    Vec3 predictedOffset(LivingEntity target, double ticks) {
        Vec3 movement = readsMotion(target) ? velocity : target.getDeltaMovement();
        if (target.onGround()) movement = movement.multiply(1, 0, 1);
        return new NagaAirPath.Target(Vec3.ZERO, movement).predicted(ticks);
    }
    private NagaAirPath.Target intercept(LivingEntity target,boolean primary){
        Vec3 movement=primary&&samples>=3&&target.getUUID().equals(tracked)?velocity:target.getDeltaMovement();
        if(target.onGround())movement=movement.multiply(1,0,1);
        // A heavy ground burst may stop long before the eruption warning ends.
        double horizon = !fitsMouth(target) && target.onGround() ? 12 : 48;
        return new NagaAirPath.Target(target.getBoundingBox().getCenter(),movement,horizon);
    }
    public boolean prepareRelocation(LivingEntity target){
        record Landing(Vec3 head,Vec3 root,float yaw,double score,List<NagaCombat.PartPose> pose,NagaRig.Surface surface){}
        List<Landing> candidates=new ArrayList<>();
        var source=NagaSourceMotion.idle(0).points().get(0).multiply(1,0,1);
        for(double distance:new double[]{3.5,5.5,8,12,16})for(int side=0;side<16;side++){
            float heading=side*22.5F;Vec3 direction=NagaRig.forward(heading);
            Vec3 head=target.position().subtract(direction.scale(distance));
            double floor=NagaTerrain.floor(naga,head.x,head.z,target.getY());
            if(!Double.isFinite(floor))floor=NagaTerrain.floor(naga,head.x,head.z,naga.getY());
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
        return prepareFlight(target, -1);
    }

    boolean refreshFlight(LivingEntity target) {
        if (prepare(target)) return true;
        // The root has moved through the dive. Don't throw away a legal, still
        // intercepting route just because the new search started elsewhere.
        if (path == null || !target.getUUID().equals(quarry)) return false;
        var primary = quarry(target, true);
        var revised = NagaAirPath.estimate(path, primary, this::clearSight);
        int minimum = (int) (CAPTURE_DAMAGE + (primary.carryable() ? NagaAction.AIR_HUNT.damage : 0));
        return commitFlight(target, primary, List.of(revised), -1, minimum, 1, false, new int[3]);
    }

    boolean prepareAmbush(LivingEntity target, int waited) {
        return prepareFlight(target, waited);
    }

    private boolean prepareFlight(LivingEntity target, int waited) {
        double floor = naga.getY(), elevation = target.getY() - floor;
        boolean low = waited >= 0 && elevation < 3;
        if (!low && (elevation < 3 || elevation > NagaAirPath.MAX_RISE + 3)) return false;
        var primary = quarry(target, true);
        var neighbors = naga.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(12),
                        e -> e != target && combat.validTarget(e) && !naga.isAlliedTo(e)).stream()
                .sorted(Comparator.comparingDouble(e -> e.distanceToSqr(target))).limit(3).map(e -> quarry(e, false)).toList();
        var surface = NagaTerrain.surface(naga, floor);
        var candidates = NagaAirPath.ambushes(naga.position(), primary, neighbors, surface, this::clearSight, low);
        int complete = (int) (CAPTURE_DAMAGE + NagaAction.AIR_HUNT.damage);
        int minimum = primary.carryable() ? complete : (int) CAPTURE_DAMAGE;
        if (waited >= 0 && waited < 132) minimum = low && primary.carryable() ? complete + 10
                : low ? complete : minimum;
        int[] checks = new int[3];
        if (commitFlight(target, primary, candidates, waited, minimum, MAX_FLIGHT_PLANS, false, checks)) return true;
        double perch = low ? Double.NaN : NagaTerrain.floor(naga, target.getX(), target.getZ(), target.getY());
        int detours = 0;
        if (Double.isFinite(perch) && Math.abs(perch-target.getY()) < 3) {
            var alternatives = NagaAirPath.perchRoutes(naga.position(), primary, surface, this::clearSight);
            detours = alternatives.size();
            if (commitFlight(target, primary, alternatives, waited, minimum, 40, true, checks)) return true;
            var wider = NagaAirPath.ambushes(naga.position(), primary, neighbors, surface, this::clearSight, false, true);
            detours += wider.size();
            if (commitFlight(target, primary, wider, waited, minimum, 24, true, checks)) return true;
        }
        planStatus = "no flight scored=" + candidates.size() + " detours=" + detours + " checked=" + checks[0] + " blocked=" + checks[1]
                + " recoveryRejected=" + checks[2] + " wait=" + waited;
        return false;
    }

    private boolean commitFlight(LivingEntity target, NagaAirPath.Quarry primary, List<NagaAirPath.Ambush> candidates,
                                 int waited, int minimum, int budget, boolean wider, int[] checks) {
        record Lane(BlockPos start, BlockPos end, int bend, int height) {}
        Set<Lane> lanes = new HashSet<>();
        int tested = 0;
        for (var candidate : candidates) {
            if (candidate.damage() < minimum) continue;
            var flight = candidate.path();
            if (!withinArena(flight.at(2))) continue;
            if (wider && (!lanes.add(new Lane(BlockPos.containing(flight.start().scale(.5)),
                    BlockPos.containing(flight.end().scale(.5)), flight.bendSide(), (int) Math.floor(flight.height()/2)))
                    || !clearHeadRoute(flight))) continue;
            if (tested++ >= budget) break;
            checks[0]++;
            if (!NagaTerrain.buried(flight.body(flight.progress(0),combat.count()),flight.start().y-1.5)
                    || !clearAmbushFlight(flight)) { checks[1]++; continue; }
            var recovery = supportedRecovery(flight, target);
            if (recovery == null || primary.carryable() && groundRelease(target, flight.impactPoint()) == null) { checks[2]++; continue; }
            var nativeExit = NagaEmergence.plan(naga, recovery.root(), recovery.yaw(), recovery.floor(), combat.count(), true);
            path = flight;
            arrival = nativeExit != null ? nativeExit : recovery;
            groundY = flight.start().y - 1.5;
            interceptTick = candidate.contact();
            quarry = target.getUUID();
            planStatus = (waited >= 0 ? "ambush" : "intercept") + " damage=" + candidate.damage() + " contact=" + interceptTick
                    + " rise=" + (int) Math.round(flight.rise()) + " wait=" + waited + " tested=" + checks[0] + (wider ? " detour" : "");
            return true;
        }
        return false;
    }

    private boolean clearHeadRoute(NagaAirPath flight) {
        for (int i = 0; i <= 24; i++) if (!clearFlightHead(flight.at(i / 24.0))) return false;
        return true;
    }
    private NagaAirPath.Quarry quarry(LivingEntity target,boolean primary){
        return new NagaAirPath.Quarry(intercept(target,primary),target.getBoundingBox(),target.position(),target.getEyePosition(),
                target.isBlocking()?target.getViewVector(1):Vec3.ZERO,fitsMouth(target),
                combat.watchesApproach(target)?target.getViewVector(1).multiply(1,0,1).normalize():Vec3.ZERO);
    }
    private boolean clearSight(Vec3 from,Vec3 to){
        return naga.level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,naga)).getType()==HitResult.Type.MISS;
    }
    private boolean clearAmbushFlight(NagaAirPath path){
        double soil=Math.min(path.start().y,path.end().y)-1.5;
        var last=path.body(path.progress(0),combat.count());
        for(int age=1;age<=NagaAction.AIR_HUNT.duration;age++){
            double progress=path.progress(age);
            if(progress>=0&&progress<=1&&!clearFlightHead(path.at(progress)))return false;
            var next=path.body(progress,combat.count());
            if(!NagaTerrain.exitStep(naga,last,next,soil))return false;
            last=next;
        }
        return true;
    }
    boolean flightStep(List<NagaCombat.PartPose> last,List<NagaCombat.PartPose> next){
        return NagaTerrain.exitStep(naga,last,next,Math.min(path.start().y,path.end().y)-1.5);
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
        release(false);resetFlight();
        groundY=naga.getY();
        departure=new NagaEmergence(combat.anchor(),combat.facing(),groundY,combat.poses(),false);
        exit=null;exitWarning=null;steers=0;
        if(!ownsPhysics){oldGravity=naga.isNoGravity();oldPhysics=naga.noPhysics;ownsPhysics=true;}
        naga.setDeltaMovement(Vec3.ZERO);naga.setNoGravity(true);naga.noPhysics=true;
    }
    boolean impactResolved(){return slam;}

    void resetFlight() {
        touched.clear();refusedContact.clear();countered=false;slam=false;
        contactResult=slamResult="none";holdAttempts=holdHits=0;
        steers=0;
    }

    boolean prepareRepeat(LivingEntity target) {
        var fallback = exit;
        if (!prepareFlight(target, 36)) return false;
        departure = fallback;
        resetFlight();
        return true;
    }

    boolean pressuresEmergingHead(LivingEntity target, NagaCombat.PartPose head) {
        if (!combat.validTarget(target) || !combat.watchesApproach(target) || naga.isAlliedTo(target)) return false;
        double reach=5.5+Math.min(2,target.getBbWidth()*.4);
        var gap=NagaTactics.exitGap(head.center(),target.getBoundingBox());
        if(gap>reach||!combat.visible(head.center(),target))return false;
        var forecast=target.getBoundingBox().move(predictedOffset(target,8));
        return gap<3.5 || NagaTactics.exitGap(head.center(),forecast)<gap-.4;
    }

    void emerge(boolean land){
        // Face the released position, not the original perch. Never change the flown path.
        if(land&&!countered&&combat.action()==NagaAction.AIR_HUNT&&combat.validTarget(naga.getTarget())){
            var refreshed=supportedRecovery(path,naga.getTarget());
            if(refreshed!=null){
                var nativeExit=NagaEmergence.plan(naga,refreshed.root(),refreshed.yaw(),refreshed.floor(),combat.count(),true);
                arrival=nativeExit!=null?nativeExit:refreshed;
            }
        }
        setExit(land&&arrival!=null?arrival:departure);
    }

    private void setExit(NagaEmergence candidate) {
        refugeExit = false;
        exitWarning = null;
        exit = candidate.trim(combat.count());
        groundY = exit.floor();
    }

    boolean chooseRefuge(LivingEntity target, Vec3 slamPoint, boolean evade) {
        if (!combat.validTarget(target)) return false;
        record Refuge(Vec3 head, float yaw, double score) {}
        double floor = slamPoint.y - .35;
        Vec3 coming = predictedOffset(target, 12).multiply(1, 0, 1).normalize();
        boolean dangerous = !fitsMouth(target) && combat.watchesApproach(target);
        Vec3 lead = refugeLead(target, dangerous ? 52 : 12);
        Vec3 future = target.position().add(lead);
        Vec3 view = target.getViewVector(1).multiply(1, 0, 1).normalize();
        var surface = NagaTerrain.surface(naga, floor);
        var threats = naga.level().getEntitiesOfClass(LivingEntity.class, new AABB(slamPoint, slamPoint).inflate(28, 8, 28),
                e -> e != target && combat.validTarget(e) && !naga.isAlliedTo(e)
                        && (e instanceof net.minecraft.world.entity.player.Player || e instanceof Mob mob && mob.getTarget() == naga));
        var candidates = new ArrayList<Refuge>();
        double[] radii = dangerous ? new double[]{13, 18, 22, 26} : new double[]{10, 14, 18};
        double previousRisk = evade ? refugeRisk(target, exitWarning.point(), exitWarning.age()) : 0;
        for (double radius : radii) for (int i = 0; i < 12; i++) {
            Vec3 horizontal = future.add(NagaRig.forward(combat.facing() + i * 30).scale(radius));
            double y = surface.height(horizontal.x, horizontal.z);
            Vec3 head = new Vec3(horizontal.x, y + 1.5, horizontal.z);
            if (!Double.isFinite(y) || Math.abs(y - floor) > 4 || !safeRefugeHead(head, target, slamPoint)) continue;
            if (evade && head.subtract(exitWarning.point()).horizontalDistanceSqr() < 6 * 6) continue;
            Vec3 outward = head.subtract(future).multiply(1, 0, 1).normalize();
            double score = Math.max(0, outward.dot(view)) * 7 + Math.max(0, outward.dot(coming)) * 6
                    + Math.abs(radius - (dangerous ? 18 : 12)) * .55 + head.subtract(slamPoint).horizontalDistance() * .12;
            if (dangerous) score += 3 * NagaTactics.exitRisk(head, target.getBoundingBox(), lead, threatReach(target));
            if (!clearSight(target.getEyePosition(), head)) score -= 3.5;
            if (lastRefuge != null && head.subtract(lastRefuge).horizontalDistanceSqr() < 36) score += 9;
            for (var threat : threats)
                score += 2 * NagaTactics.exitRisk(head, threat.getBoundingBox(), refugeLead(threat, 28), threatReach(threat));
            Vec3 toward = future.subtract(head);
            candidates.add(new Refuge(head, (float) Math.toDegrees(Math.atan2(-toward.x, toward.z)), score));
        }
        candidates.sort(Comparator.comparingDouble(Refuge::score));
        Vec3 neutral = NagaSourceMotion.idle(0).points().get(0).multiply(1, 0, 1);
        NagaEmergence fallback = null;
        for (var candidate : candidates.stream().limit(10).toList()) for (float turn : new float[]{0, -35, 35}) {
            float yaw = candidate.yaw() + turn;
            Vec3 head = candidate.head();
            double y = head.y - 1.5;
            Vec3 root = new Vec3(head.x, y, head.z).subtract(NagaRig.rotate(neutral, yaw));
            var found = NagaEmergence.plan(naga, root, yaw, y, combat.count(), true);
            if (found == null) continue;
            var tell = found.tell(NagaTerrain.surface(naga, y));
            if (!safeRefugeHead(tell.point().add(0, 1.5, 0), target, slamPoint)) continue;
            double actualRisk = dangerous ? refugeRisk(target, tell.point(), tell.age() + 2 * NagaAction.REFUGE.duration) : 0;
            if (evade && (tell.point().subtract(exitWarning.point()).horizontalDistanceSqr() < 6 * 6
                    || actualRisk + 1.5 >= previousRisk)) continue;
            if (fallback == null) fallback = found;
            if (actualRisk <= 1 || evade) return useRefuge(found);
        }
        return fallback != null && useRefuge(fallback);
    }

    private boolean useRefuge(NagaEmergence found) {
        setExit(found);
        refugeExit = true;
        lastRefuge = exitTell();
        planStatus += " refuge=" + BlockPos.containing(lastRefuge).toShortString();
        return true;
    }

    private static double threatReach(LivingEntity target) {
        return 7 + Math.min(5, target.getBbWidth() * .8);
    }

    private Vec3 refugeLead(LivingEntity target, int ticks) {
        var lead = predictedOffset(target, ticks);
        if (lead.horizontalDistanceSqr() > 10 * 10)
            return lead.multiply(1, 0, 1).normalize().scale(10).add(0, lead.y, 0);
        return lead;
    }

    private double refugeRisk(LivingEntity target, Vec3 tell, int age) {
        int horizon = (age + NagaEmergence.ENTRY + 1) / 2; // Earliest reveal while the exit runs at double speed.
        return NagaTactics.exitRisk(tell.add(0, 1.5, 0), target.getBoundingBox(), refugeLead(target, horizon), threatReach(target));
    }

    boolean exitPressured(LivingEntity target) {
        return combat.validTarget(target) && !fitsMouth(target) && combat.watchesApproach(target) && exitWarning != null
                && refugeRisk(target, exitWarning.point(), exitWarning.age()) > 2;
    }

    private boolean safeRefugeHead(Vec3 head, LivingEntity target, Vec3 slamPoint) {
        double threatGap = Math.max(7, target.getBbWidth() * .5 + 5);
        return head.subtract(slamPoint).horizontalDistanceSqr() >= 7 * 7
                && head.subtract(target.position()).horizontalDistanceSqr() >= threatGap * threatGap && clearFlightHead(head);
    }

    void warnExit() {
        if (!(naga.level() instanceof ServerLevel level)) return;
        exitWarning = exit.tell(NagaTerrain.surface(naga,exit.floor()));
        Vec3 p = exitWarning.point();
        level.sendParticles(ParticleTypes.CLOUD, p.x, p.y + .12, p.z, 22, 1.3, .08, 1.3, .035);
        level.playSound(null, p.x, p.y, p.z, SoundEvents.WARDEN_DIG, naga.getSoundSource(), 1.3F, 1.25F);
    }

    boolean exitFits() {
        return exit != null && exit.fits(naga, NagaTerrain.surface(naga, exit.floor()));
    }

    boolean recoverExit(){
        if(departure==null)return false;
        departure=departure.trim(combat.count());
        if(departure.fits(naga,NagaTerrain.surface(naga,departure.floor()))){emerge(false);return true;}
        double floor=departure.floor();
        Vec3 neutral=NagaSourceMotion.idle(0).points().get(0).multiply(1,0,1);
        Vec3 origin=departure.settled().get(0).center();
        for(double range:new double[]{0,4,8,14,20,28})for(int side=0;side<8;side++){
            float yaw=departure.yaw()+side*45;
            Vec3 head=origin.add(NagaRig.forward(yaw).scale(range));
            double y=NagaTerrain.floor(naga,head.x,head.z,floor);
            if(!Double.isFinite(y)||!withinArena(head))continue;
            Vec3 root=new Vec3(head.x,y,head.z).subtract(NagaRig.rotate(neutral,yaw));
            var alternative=NagaEmergence.plan(naga,root,yaw,y,combat.count(),false);
            if(alternative!=null){setExit(alternative);return true;}
        }
        // A player can seal every nearby opening. Retry from below without phasing
        // through the new blocks or restarting the damaging part of the ambush.
        return false;
    }
    private boolean clearFlightHead(Vec3 point){
        return withinArena(point)&&naga.level().hasChunkAt(BlockPos.containing(point))
                &&!naga.level().getBlockCollisions(naga,new AABB(point.x-1.35,point.y-.8,point.z-1.35,
                point.x+1.35,point.y+1.2,point.z+1.35)).iterator().hasNext();
    }
    NagaAirPath steer(int age) {
        int t=age-NagaAction.ERUPTION_WARNING;
        if(t<4||t%4!=0||countered||!captured.isEmpty()||samples<3||path==null
                ||naga.level().getGameTime()-trackedAt>2)return path;
        var target=naga.getTarget();
        if(!combat.validTarget(target)||!target.getUUID().equals(tracked))return path;
        double phase=t/(double)path.flightTicks();
        var candidate=path.steer(phase,intercept(target,true),interceptTick);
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
    boolean fitsMouth(LivingEntity entity) {
        return entity.getBbWidth()<=2.8&&entity.getBbHeight()<=4;
    }
    public boolean canCarry(Entity entity) {
        return combat.action()==NagaAction.AIR_HUNT&&!countered&&entity instanceof LivingEntity living
                &&combat.validTarget(living)&&!naga.isAlliedTo(living)&&fitsMouth(living)&&captured.size()<3;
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
        int landing=path.impactAge();
        if(age<=NagaAction.ERUPTION_WARNING&&age%3==0){
            Vec3 p=path.start();
            level.sendParticles(ParticleTypes.CLOUD,p.x,p.y-1.3,p.z,18,1.8,.1,1.8,.04);
            if(age==3)naga.playSound(SoundEvents.WARDEN_DIG,2,.75F);
        }
        if(age==NagaAction.ERUPTION_WARNING)naga.playSound(SoundEvents.GENERIC_EXPLODE,2,.75F);
        captured.keySet().removeIf(id->!(level.getEntity(id) instanceof LivingEntity e)||!e.isAlive()||e.level()!=level);
        Vec3 guardSource = age >= landing ? path.impactPoint() : NagaRoar.mouth(poses.get(0));
        for(UUID id:List.copyOf(captured.keySet())){
            if(level.getEntity(id) instanceof LivingEntity victim){
                if(victim.getVehicle()!=naga){captured.remove(id);continue;}
                if(!combat.validTarget(victim)){release(true);break;}
                if(combat.guardCapture(victim,guardSource)){counter();break;}
                victim.fallDistance=0;
            }
        }
        // Resolve every guard before any pressure on this tick. Landing owns its own tick.
        if(!countered&&age<landing)for(UUID id:List.copyOf(captured.keySet())){
            Capture capture=captured.get(id);
            if(capture!=null&&age>=capture.nextDamage()&&level.getEntity(id) instanceof LivingEntity victim
                    &&victim.isAlive()&&victim.getVehicle()==naga){
                captured.put(id,new Capture(age+HOLD_INTERVAL,capture.releaseFallback()));
                var hit=combat.hit(NagaHit.Kind.HOLD,victim,guardSource,HOLD_DAMAGE,true);
                if(id.equals(quarry)){holdAttempts++;if(hit.landed())holdHits++;}
                if(hit.outcome()==NagaHit.Outcome.SHIELD){counter();break;}
            }
        }
        if(!countered&&age>=NagaAction.ERUPTION_WARNING&&age<landing&&!previous.isEmpty()){
            Vec3 from=NagaRoar.mouth(previous.get(0)),to=NagaRoar.mouth(poses.get(0));
            AABB area=new AABB(from,to).inflate(2.5);
            var candidates=level.getEntitiesOfClass(LivingEntity.class,area).stream()
                    .filter(combat::validTarget).filter(v->!naga.isAlliedTo(v)&&!touched.contains(v.getUUID()))
                    .sorted(Comparator.comparingDouble(v->v.position().distanceToSqr(from))).toList();
            for(var victim:candidates){
                UUID id=victim.getUUID();
                if(refusedContact.getOrDefault(id,0)>age||!NagaAirPath.sweptMouth(from,to,victim.getBoundingBox()))continue;
                Vec3 closest=NagaAirPath.closest(from,to,victim.getBoundingBox().getCenter());
                if(!clearSight(closest,victim.getEyePosition()))continue;
                boolean primary = id.equals(quarry);
                boolean carry=canCarry(victim);
                var hit=combat.hit(NagaHit.Kind.CAPTURE,victim,from,CAPTURE_DAMAGE,carry);
                if(hit.outcome()==NagaHit.Outcome.SHIELD){
                    if(primary)contactResult="shield";
                    counter();break;
                }
                if(hit.outcome()==NagaHit.Outcome.REFUSED){
                    // A protected pose can end while it is still in the sweep.
                    if(primary)contactResult="refused";
                    refusedContact.put(id,age+4);continue;
                }
                touched.add(id);
                if(primary)contactResult=hit.landed()?"direct":"no_loss";
                if(!hit.landed()||!carry||!victim.isAlive())continue;
                Vec3 fallback = victim.position();
                if(victim.isPassenger())victim.stopRiding();
                if(victim.startRiding(naga,true)){
                    captured.put(id,new Capture(age+HOLD_INTERVAL,fallback));victim.fallDistance=0;
                    if(primary)contactResult="held";
                }
            }
        }
        if(age>=landing&&!slam){slam=true;impact();}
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
    Vec3 soilLanding() { return path.impactPoint(); }

    boolean fullyBuried(List<NagaCombat.PartPose> poses) {
        return NagaTerrain.buried(poses, Math.min(path.start().y, path.end().y) - 1.5);
    }

    boolean shouldSeekRefuge() {
        return slam && !countered && (!contactResult.equals("none") || slamResult.equals("hit"));
    }

    private void impact() {
        if(!(naga.level() instanceof ServerLevel level))return;
        Vec3 at=path.impactPoint();
        Set<UUID> held=Set.copyOf(captured.keySet());
        if(!countered){
            for(UUID id:held)if(level.getEntity(id) instanceof LivingEntity victim&&victim.isAlive()&&victim.getVehicle()==naga){
                var hit=combat.hit(NagaHit.Kind.SLAM,victim,at,NagaAction.AIR_HUNT.damage,true);
                if(id.equals(quarry))slamResult=outcome(hit);
                if(hit.outcome()==NagaHit.Outcome.SHIELD){counter();break;}
            }
            if(!countered){
                if(quarry!=null&&level.getEntity(quarry) instanceof LivingEntity victim&&combat.validTarget(victim)
                        &&!naga.isAlliedTo(victim)&&!held.contains(quarry))
                    slamResult=splash(victim,at);
                for(var victim:level.getEntitiesOfClass(LivingEntity.class,new AABB(at,at)
                        .inflate(NagaAirPath.SLAM_RADIUS,NagaAirPath.SLAM_HEIGHT,NagaAirPath.SLAM_RADIUS)))
                    if(combat.validTarget(victim)&&!naga.isAlliedTo(victim)&&!held.contains(victim.getUUID())&&!victim.getUUID().equals(quarry))
                        splash(victim,at);
            }
        }
        if(countered)slamResult="countered";
        release(true,!countered);
        level.sendParticles(ParticleTypes.EXPLOSION,at.x,at.y+.15,at.z,8,2,.2,2,.01);
        level.sendParticles(ParticleTypes.CLOUD,at.x,at.y-.20,at.z,70,3,.1,3,.08);
        naga.playSound(SoundEvents.GENERIC_EXPLODE,3,.65F);
    }
    private String splash(LivingEntity victim, Vec3 at) {
        var box=victim.getBoundingBox();
        if(!NagaAirPath.slamReaches(at,box,victim.getY()))return "out_of_range";
        if(!clearSight(at,NagaAirPath.slamContact(at,box)))return "occluded";
        return outcome(combat.hit(NagaHit.Kind.SLAM,victim,at,NagaAction.AIR_HUNT.damage,false));
    }
    private static String outcome(NagaHit hit) {
        return hit.outcome().name().toLowerCase(Locale.ROOT);
    }
    public void release(boolean protectFall) { release(protectFall, false); }

    private void release(boolean protectFall, boolean landed) {
        releasing=true;
        for(var passenger:List.copyOf(naga.getPassengers()))if(isCaptured(passenger)){
            Capture capture=captured.get(passenger.getUUID());
            Vec3 safe=landed&&path!=null?groundRelease(passenger,path.impactPoint()):null;
            if(safe==null&&releaseClear(passenger,passenger.position()))safe=passenger.position();
            if(safe==null&&capture!=null&&releaseClear(passenger,capture.releaseFallback()))safe=capture.releaseFallback();
            if(safe==null)safe=groundRelease(passenger,passenger.position());
            passenger.stopRiding();passenger.fallDistance=0;
            if(safe!=null){
                if(passenger instanceof ServerPlayer player)player.connection.teleport(safe.x,safe.y,safe.z,player.getYRot(),player.getXRot());
                else passenger.setPos(safe);
            }
            passenger.setDeltaMovement(Vec3.ZERO);
            if(protectFall&&passenger instanceof LivingEntity living)
                living.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING,100,0,false,false));
        }
        captured.clear();releasing=false;
    }

    private Vec3 groundRelease(Entity entity, Vec3 base) {
        for(double radius:new double[]{1.8,2.8,3.8,4.5})for(int angle=0;angle<8;angle++){
            Vec3 p=base.add(Math.cos(angle*Math.PI/4)*radius,0,Math.sin(angle*Math.PI/4)*radius);
            double floor=NagaTerrain.floor(naga,p.x,p.z,base.y);
            if(!Double.isFinite(floor)||Math.abs(floor-base.y)>2.5)continue;
            p=new Vec3(p.x,floor+.08,p.z);
            if(releaseClear(entity,p)&&clearSight(base,p.add(0,.35,0)))return p;
        }
        return null;
    }

    private boolean releaseClear(Entity entity, Vec3 p) {
        return withinArena(p)&&naga.level().hasChunkAt(BlockPos.containing(p))
                &&naga.level().noCollision(entity,entity.getBoundingBox().move(p.subtract(entity.position())));
    }
    void savePhysics(CompoundTag tag) {
        if(ownsPhysics)tag.putBoolean("WonderlandNagaAirRestoreGravity",oldGravity);
    }
    void restorePhysics(CompoundTag tag) {
        end();
        if(tag.contains("WonderlandNagaAirRestoreGravity"))naga.setNoGravity(tag.getBoolean("WonderlandNagaAirRestoreGravity"));
    }
    public void end() {
        release(true);path=null;arrival=departure=exit=null;exitWarning=null;
        if(ownsPhysics){naga.setNoGravity(oldGravity);naga.noPhysics=oldPhysics;ownsPhysics=false;}
    }
}
