package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.combat.collision.OrientedBox;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import org.joml.Vector3d;
import twilightforest.entity.boss.Naga;
import twilightforest.entity.boss.NagaSegment;
import java.util.*;

/** One authoritative whole-body motion, with reactive anticipation and committed contact windows. */
public final class NagaCombat {
    public record PartPose(Vec3 center, float yaw, float pitch) {
        public PartPose lerp(PartPose other, double t) {
            return new PartPose(center.lerp(other.center, t), yaw + Mth.wrapDegrees(other.yaw - yaw) * (float)t,
                    pitch + Mth.wrapDegrees(other.pitch - pitch) * (float)t);
        }
    }
    private final Naga naga;
    private final NagaTailState tail = new NagaTailState();
    private final NagaTactics tactics = new NagaTactics();
    private final NagaAirMemory airMemory = new NagaAirMemory();
    private final NagaAirAttack air;
    private final Set<UUID> contacts = new HashSet<>();
    private final Set<String> scaleContacts = new HashSet<>();
    private final List<ResonantScale> scales = new ArrayList<>();
    private List<PartPose> poses = List.of(), previous = List.of(), stance = List.of();
    private NagaAction action = NagaAction.IDLE, previousAction = NagaAction.IDLE;
    private Vec3 anchor, actionRoot, lastRoot, aim = Vec3.ZERO, roarOrigin = Vec3.ZERO;
    private float facing, headDamage;
    private double rootScale = 1, idleAge, previousJaw, jaw = 5;
    private int age, sequence, cooldown, restTicks, decisionDelay, failures, flank = 1, strikeId;
    private int receivedAt, previousAge, scaleBreaks, resonanceChain, movementChain;
    private boolean opened, enraged, rageAnnounced, recovering, bodyDamage, hit;
    private boolean reaction, failedMotion, stopping;
    private UUID decisionTarget;
    private long lastServerTick = Long.MIN_VALUE;
    private double fan=.12,previousFan=.12;
    private boolean dismembered,completingEncounter;
    private float completionMaximum;
    private final long[] sectionHits=new long[12];

    public NagaCombat(Naga naga) { this.naga = naga; air=new NagaAirAttack(naga,this); }
    public NagaAirAttack air(){return air;}
    public boolean dismembered(){return dismembered;}
    public boolean hasTailFan(){return count()==12&&!dismembered;}
    public int remainingRemnants(){return naga.level() instanceof ServerLevel level?NagaRemnantLedger.get(level).remaining(naga.getUUID()):0;}
    public float battleProgress(){
        if(!dismembered||!(naga.level() instanceof ServerLevel level))return naga.getHealth()/naga.getMaxHealth();
        return Mth.clamp(NagaRemnantLedger.get(level).health(naga.getUUID())/Math.max(1,completionMaximum),0,1);
    }
    public int airborneTicks(){return airMemory.ticks();}
    public double fan(){return fan;}
    public double renderFan(float partial){return Mth.lerp(renderFraction(partial),previousFan,fan);}
    public boolean subterranean(){return action==NagaAction.BURROW||action==NagaAction.AIR_HUNT||action==NagaAction.EMERGE;}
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
    private double renderFraction(float partial) { return Mth.clamp(naga.tickCount - receivedAt + partial, 0, 1); }
    public List<PartPose> renderPoses(float partial) { return interpolate(previous, poses, renderFraction(partial)); }
    public double renderAge(float partial) {
        return previousAction == action ? Mth.lerp(renderFraction(partial), previousAge, age) : age;
    }
    public double renderJaw(float partial) { return Mth.lerp(renderFraction(partial), previousJaw, jaw); }
    public NagaAction renderAction(float partial) { return action; }
    private NagaRig.Surface surface() { return (x,z) -> NagaTerrain.floor(naga, x, z, naga.getY()); }
    private Vec3 headGround() { var p = poses.get(0).center(); return new Vec3(p.x, naga.getY(), p.z); }
    private float targetYaw(LivingEntity target) {
        Vec3 direction = target.position().subtract(anchor);
        return (float)Math.toDegrees(Math.atan2(-direction.x, direction.z));
    }
    public void tickDecision() {
        if(dismembered){stopMovement();return;}
        if (naga.level().isClientSide || !naga.isAlive() || !hasPose()) return;
        tactics.tick();
        if (cooldown > 0) cooldown--;
        if (restTicks > 0) restTicks--;
        if (decisionDelay > 0) decisionDelay--;
        scales.removeIf(s -> !s.isAlive());
        LivingEntity target = naga.getTarget();
        if(validTarget(target)){
            if(!target.getUUID().equals(decisionTarget)){airMemory.reset();decisionTarget=target.getUUID();resonanceChain=0;}
            airMemory.tick(!target.onGround()&&target.getY()>naga.getY()+4&&!air.isCaptured(target));
        }else airMemory.tick(false);
        if(subterranean()){stopMovement();return;}
        if(action.turning()){stopMovement();return;}
        if (!validTarget(target)) { if (busy() && !reaction) cancel(); return; }
        if (busy()) { stopMovement(); return; }
        if (restTicks > 0 || decisionDelay > 0) { stopMovement(); return; }
        double distance = headGround().distanceTo(target.position());
        if ((!opened || !rageAnnounced && naga.getHealth() <= naga.getMaxHealth() * .5F)
                && naga.hasLineOfSight(target) && distance < 26 && start(NagaAction.ROAR)) return;
        float wanted = targetYaw(target);
        // Large direction changes are complete source turns. No large yaw blend into a walk.
        if(Math.abs(Mth.wrapDegrees(wanted-facing))>70&&tryTurn(target))return;
        if (cooldown == 0) {
            EnumSet<NagaAction> legal = EnumSet.noneOf(NagaAction.class);
            if(opened&&distance<50&&count()>=6&&(tactics.ready(NagaAction.BURROW)||airMemory.persistent()))
                legal.add(NagaAction.BURROW);
            for (var candidate : new NagaAction[]{NagaAction.BITE,NagaAction.DOUBLE_BITE,NagaAction.TAIL,NagaAction.CHARGE}) {
                if (!tactics.ready(candidate) || candidate == NagaAction.DOUBLE_BITE && !enraged
                        || candidate == NagaAction.TAIL && !hasTailFan()
                        || candidate == NagaAction.CHARGE && (distance < 11 || distance > 30)) continue;
                if (canReach(candidate, target, candidate == NagaAction.TAIL ? facing : aimedYaw(wanted), attackScale(candidate, distance)))
                    legal.add(candidate);
            }
            if (scales.stream().anyMatch(s -> s.readyForResonance() && s.distanceToSqr(target) < 16) || scaleBreaks >= 2 && resonanceChain > 0) {
                if (tactics.ready(NagaAction.RESONATE)) legal.add(NagaAction.RESONATE);
            }
            if (scales.isEmpty() && hasTailFan() && distance > 5 && distance < 25 && tactics.ready(NagaAction.SCATTER))
                legal.add(NagaAction.SCATTER);
            // A scale setup gets one flank before its call, providing time to break the objects.
            if (resonanceChain == 1 && !legal.contains(NagaAction.BITE) && scaleBreaks < 2 && reposition(target, true)) {
                resonanceChain = 2; return;
            }
            while (!legal.isEmpty()) {
                NagaAction choice = tactics.choose(legal, distance, target.isBlocking(),
                        target.getDeltaMovement().dot(target.position().subtract(anchor)) > .08,
                        naga.getRandom().nextDouble(),airMemory);
                if (choice == NagaAction.IDLE) break;
                if (start(choice)) return;
                legal.remove(choice);
            }
        }
        if (!reposition(target, false)) { failures++; flank = -flank; decisionDelay = 14; }
    }
    private float aimedYaw(float wanted) {
        return facing + Mth.clamp(Mth.wrapDegrees(wanted - facing), -25, 25);
    }
    private double attackScale(NagaAction action, double distance) {
        return 1;
    }
    private boolean reposition(LivingEntity target, boolean flankOnly) {
        float difference = Mth.wrapDegrees(targetYaw(target) - facing);
        if(Math.abs(difference)>70&&tryTurn(target))return true;
        float heading = facing + Mth.clamp(difference, -12, 12);
        double distance = headGround().distanceTo(target.position());
        NagaAction move = flankOnly || Math.abs(difference) > 55 || failures > 0
                ? flank > 0 ? NagaAction.STRAFE_RIGHT : NagaAction.STRAFE_LEFT
                : distance < 4 ? NagaAction.RETREAT : NagaAction.ADVANCE;
        double scale = move == NagaAction.ADVANCE ? Mth.clamp((distance - 4) / 9.5, .75, 1)
                : move == NagaAction.RETREAT ? .8 : .75;
        if (begin(move, heading, scale, false)) { failures = 0; return true; }
        NagaAction alternative = move == NagaAction.STRAFE_RIGHT ? NagaAction.STRAFE_LEFT : NagaAction.STRAFE_RIGHT;
        return begin(alternative, facing, .75, false);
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
        Vec3 target = validTarget(naga.getTarget()) ? naga.getTarget().position() : null;
        return NagaRig.action(poses, next, tick, heading, anchor, scale, surface(), target);
    }
    private boolean canReach(NagaAction next, LivingEntity target, float heading, double scale) {
        if (!naga.hasLineOfSight(target)) return false;
        int first = next == NagaAction.TAIL ? Math.max(8, count() - 3) : 0, last = next == NagaAction.TAIL ? count() : 0;
        var targetBox = axisBox(target.getBoundingBox());
        for (int tick = next.activeStart; tick < next.lastActiveTick(); tick++) {
            if (!next.active(tick)) continue;
            var a = planned(next, tick - 1, heading, scale); var b = planned(next, tick, heading, scale);
            if (a.isEmpty() || b.isEmpty()) return false;
            for (int part = first; part <= last; part++)
                for (int sample = 0; sample <= 4; sample++)
                    if (NagaDimensions.box(interpolatePart(a.get(part),b.get(part),sample/4.0,part), part, true).intersects(targetBox)) return true;
        }
        return false;
    }
    public boolean start(NagaAction next) {
        if (naga.level().isClientSide || !hasPose()||dismembered) return false;
        if (next == NagaAction.IDLE) { cancel(); return true; }
        if (busy() || next == NagaAction.TAIL && !hasTailFan() || next == NagaAction.SCATTER && !hasTailFan()) return false;
        var target = naga.getTarget();
        if(next==NagaAction.OBSERVE){observe();return true;}
        if(next.turning())return begin(next,facing,1,false);
        if(next==NagaAction.AIR_HUNT||next==NagaAction.EMERGE)return false;
        if(next==NagaAction.BURROW){
            if(count()<6||!validTarget(target)||!air.prepare(target))return false;
            air.begin();
            return begin(next,facing,1,true);
        }
        float heading = next == NagaAction.TAIL || !validTarget(target) ? facing : aimedYaw(targetYaw(target));
        double distance = validTarget(target) ? headGround().distanceTo(target.position()) : 16;
        return begin(next, heading, attackScale(next, distance), false);
    }
    private boolean begin(NagaAction next, float heading, double scale, boolean forced) {
        if (!forced) {
            List<PartPose> before = poses;
            for (int tick = 1; tick <= next.duration; tick++) {
                var frame = planned(next, tick, heading, scale);
                if (!NagaTerrain.step(naga, before, frame, NagaSourceMotion.maximumStep(next, count()))) return false;
                before = frame;
            }
        }
        stance = poses; actionRoot = anchor; rootScale = scale; facing = heading;
        action = next; age = 0; sequence++; contacts.clear(); strikeId = 0; headDamage = 0; hit = false;
        restTicks = 0; recovering = false; failedMotion = false; reaction = next == NagaAction.STAGGER; stopping = false;
        var target = naga.getTarget();
        aim = validTarget(target) ? target.position() : headGround().add(NagaRig.forward(facing).scale(8));
        tactics.started(next);
        if (next == NagaAction.ROAR) {
            opened = true;
            if (naga.getHealth() <= naga.getMaxHealth() * .5F) { enraged = true; rageAnnounced = true; }
            roarOrigin = Vec3.ZERO;
        }
        if (!next.locomotion()&&!next.turning()) {
            movementChain = 0;
            naga.playSound(twilightforest.init.TFSounds.NAGA_RATTLE.get(), 1.1F, next == NagaAction.DOUBLE_BITE ? 1.35F : .8F);
        } else movementChain++;
        naga.setDazed(reaction); stopMovement();
        return true;
    }
    public void cancel() {
        if(dismembered){stopMovement();return;}
        if(subterranean()){abortAir();return;}
        if (!busy() || stopping) { stopMovement(); return; }
        // Advance into a native reaction instead of rewinding the attack like a video.
        begin(NagaAction.STAGGER, facing, 0, true);
        recovering = true; stopping = true;
    }
    public void stagger() {
        if(dismembered)return;
        if(subterranean()){air.counter(); if(action==NagaAction.BURROW)abortAir();return;}
        if (hasPose()) { begin(NagaAction.STAGGER, facing, 0, true); recovering = true; stopping = true; }
    }
    public void onHeadDamage(float damage) {
        if (bodyDamage || damage <= 0 || !busy() || reaction) return;
        headDamage += damage;
        if (headDamage >= Math.max(8, naga.getMaxHealth() * .045F)) stagger();
    }
    public void stopMovement() {
        naga.getNavigation().stop();NagaMoveControl.stop(naga);
        if(subterranean())naga.setDeltaMovement(Vec3.ZERO);
    }
    public void updateBody() {
        if (naga.level().isClientSide) { applyBody(); return; }
        if (!naga.isAlive()) { cleanUp(); return; }
        if(dismembered){tickRemnants();return;}
        previous = poses; previousJaw = jaw; previousFan=fan;
        if (lastRoot == null || naga.position().distanceToSqr(lastRoot) > 64) {
            air.end();
            action = NagaAction.IDLE; age = 0; reaction = recovering = false; contacts.clear(); idleAge = 0;
            facing = naga.getYRot();
            Vec3 headOffset = NagaRig.rotate(NagaSourceMotion.idle(0).points().get(0).multiply(1,0,1), facing);
            anchor = naga.position().subtract(headOffset);
            poses = NagaRig.idle(anchor, facing, count(), 0, surface()); previous = poses;
        }
        if (!hasPose()) { lastRoot = naga.position(); return; }
        stopMovement();
        if(subterranean()){
            tickAir();
        }else if(action==NagaAction.OBSERVE){
            age++;
            var next=NagaRig.observe(stance,age,facing,anchor,surface());
            if(NagaTerrain.step(naga,poses,next,3))poses=next;
            jaw += (NagaSourceMotion.jaw(NagaAction.IDLE,age)-jaw)*.15;
            if(age>=NagaAction.OBSERVE.duration){
                action=NagaAction.IDLE;age=0;idleAge=20;stance=List.of();sequence++;restTicks=12;cooldown=12;
                tryTurn(naga.getTarget());
            }
        }else if (busy()) {
            int nextAge = age + 1;
            // Anticipation can turn slowly. The contact window itself never follows a sidestep.
            float proposedFacing = facing;
            var target = naga.getTarget();
            if ((action == NagaAction.BITE || action == NagaAction.DOUBLE_BITE) && validTarget(target)
                    && nextAge < Math.max(NagaSourceMotion.entry(action), action.activeStart - 8)) {
                proposedFacing += Mth.clamp(Mth.wrapDegrees(targetYaw(target) - facing), -.8F, .8F);
                aim = aim.lerp(target.position().add(target.getDeltaMovement().multiply(1,0,1).scale(3)),.18);
            }
            var next = NagaRig.action(stance, action, nextAge, proposedFacing, actionRoot, rootScale, surface(), aim);
            if (!failedMotion && NagaTerrain.step(naga, poses, next, NagaSourceMotion.maximumStep(action, count()))) {
                facing = proposedFacing; poses = next; age = nextAge;
                anchor = actionRoot.add(NagaRig.rotate(NagaSourceMotion.frame(action, age).root().scale(rootScale), facing));
                jaw = NagaSourceMotion.jaw(action, age);
                if (!reaction) {
                    events();
                    if (action.active(age)) hitTargets();
                }
            } else if (reaction) {
                // An obstacle may block the recoil too: settle in place, close all contacts, then resume.
                failedMotion = true; age = nextAge; jaw += (5 - jaw) * .2;
            } else { failures++; cancel(); }
            if (age >= action.duration) finish();
        } else {
            idleAge++;
            var idle = NagaRig.idle(anchor, facing, count(), idleAge, surface());
            if (!idle.isEmpty()) {
                var next = NagaRig.blend(poses, idle, .16, surface());
                if (NagaTerrain.step(naga, poses, next, 2)) poses = next;
            }
            jaw = NagaSourceMotion.jaw(NagaAction.IDLE, idleAge);
        }
        fan=NagaTailFan.step(fan,action,age);
        var head = poses.get(0).center();
        naga.setPos(head.x, subterranean()?air.groundY():naga.getY(), head.z);
        naga.setYRot(facing); naga.yBodyRot = naga.yHeadRot = facing;
        lastRoot = naga.position(); applyBody(); NagaNetwork.sync(naga);
    }
    private void finish() {
        if(action==NagaAction.TAIL){observe();return;}
        if(action.turning()){
            anchor=actionRoot.add(NagaRig.rotate(NagaSourceMotion.endOffset(action),facing));
            facing=Mth.wrapDegrees(facing+NagaSourceMotion.endYaw(action));
            action=NagaAction.IDLE;age=0;idleAge=0;sequence++;stance=List.of();contacts.clear();
            restTicks=12;cooldown=12;reaction=recovering=false;failures=0;return;
        }
        if (action == NagaAction.SCATTER) resonanceChain = 1;
        if (action == NagaAction.RESONATE) resonanceChain = 0;
        restTicks = action.locomotion() ? 3 : tactics.recovery(action, reaction, enraged);
        if (action.activeStart >= 0 && !hit && !reaction) restTicks = Math.max(restTicks, 42);
        if (action.locomotion() && movementChain >= 2) { movementChain = 0; flank = -flank; }
        action = NagaAction.IDLE; age = 0; sequence++; recovering = reaction = false;
        cooldown = restTicks; decisionDelay = 0; stance = List.of(); contacts.clear(); idleAge = 0;
        naga.setDazed(false); naga.setCharging(false);
    }
    private void observe(){
        var placement=NagaRig.idlePlacement(poses,naga.getY());
        facing=placement.yaw();anchor=placement.root();
        stance=poses;actionRoot=anchor;action=NagaAction.OBSERVE;age=0;sequence++;
        contacts.clear();reaction=recovering=false;stopMovement();naga.setDazed(false);
    }
    private void transitionAir(NagaAction next){
        stance=poses;action=next;age=0;sequence++;contacts.clear();
    }
    private void tickAir(){
        age++;
        if(action==NagaAction.BURROW){
            poses=NagaRig.subterranean(stance,action,age,facing,actionRoot,surface());
            jaw=NagaSourceMotion.jaw(action,Math.min(age,NagaSourceMotion.sourceEnd(action)));
            if(age%5==0&&age<65&&naga.level() instanceof ServerLevel level){
                Vec3 p=poses.get(0).center();
                level.sendParticles(ParticleTypes.CLOUD,p.x,naga.getY()+.15,p.z,12,1.5,.1,1.5,.04);
            }
            if(age>=action.duration){
                var target=naga.getTarget();
                if(validTarget(target))air.prepare(target);
                transitionAir(NagaAction.AIR_HUNT);
                aim=air.path().start();
            }
        }else if(action==NagaAction.AIR_HUNT){
            NagaAirPath path=air.path();
            if(age<12){
                Vec3 offset=path.start().subtract(stance.get(0).center()).multiply(1,0,1).scale(NagaRig.smooth(age/12.0));
                poses=stance.stream().map(p->new PartPose(p.center().add(offset),p.yaw(),p.pitch())).toList();
            }else{
                double t=(age-18)/(double)path.flightTicks();
                if(t>1)t=1+(age-18-path.flightTicks())/(double)(NagaAction.AIR_HUNT.duration-18-path.flightTicks())*1.35;
                poses=path.body(t,count());
            }
            jaw=air.countered()?8:65;
            air.tick(age,previous,poses);
            if(age>=action.duration){
                Vec3 landing=path.end();
                var frame=NagaSourceMotion.frame(NagaAction.EMERGE,NagaSourceMotion.sourceEnd(NagaAction.EMERGE));
                actionRoot=new Vec3(landing.x,naga.getY(),landing.z).subtract(NagaRig.rotate(frame.points().get(0).multiply(1,0,1),facing));
                transitionAir(NagaAction.EMERGE);
            }
        }else if(action==NagaAction.EMERGE){
            poses=NagaRig.subterranean(stance,action,age,facing,actionRoot,surface());
            jaw=NagaSourceMotion.jaw(action,age);
            if(age%8==0&&age<60&&naga.level() instanceof ServerLevel level){
                Vec3 p=poses.get(0).center();
                level.sendParticles(ParticleTypes.CLOUD,p.x,naga.getY()+.2,p.z,8,1,.1,1,.03);
            }
            if(age>=action.duration){
                boolean countered=air.countered();air.end();
                anchor=actionRoot.add(NagaRig.rotate(NagaSourceMotion.frame(action,age).root(),facing));
                if(countered){begin(NagaAction.STAGGER,facing,0,true);recovering=true;stopping=true;}
                else observe();
            }
        }
    }
    private void abortAir(){
        air.release(true);
        if(action==NagaAction.AIR_HUNT){air.counter();return;}
        // Return through the native emergence even if the original target dies or unloads.
        if(action!=NagaAction.EMERGE){
            transitionAir(NagaAction.EMERGE);
        }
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
                Vec3 landing = aim.add(across.scale(i * 2.8)).add(fromBoss.scale(2.5 - Math.abs(i) * .8));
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
            naga.playSound(SoundEvents.RAVAGER_ROAR,3,enraged ? .65F : .8F);
            naga.playSound(SoundEvents.ENDER_DRAGON_GROWL,1.2F,.65F);
        }
        if (age <= release || age > release + NagaRoar.WAVE_TICKS) return;
        double radius = NagaRoar.radius(age), before = NagaRoar.radius(age - 1);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class,new AABB(roarOrigin,roarOrigin).inflate(radius+2))) {
            if (!validTarget(victim) || contacts.contains(victim.getUUID())
                    || !NagaRoar.crosses(roarOrigin,victim.getBoundingBox(),before,radius) || !visible(roarOrigin,victim)) continue;
            contacts.add(victim.getUUID());
            if (block(victim,roarOrigin)) {
                Vec3 spark = victim.getEyePosition().add(victim.getViewVector(1).scale(.6));
                level.sendParticles(ParticleTypes.CRIT,spark.x,spark.y,spark.z,8,.25,.25,.25,.08);
            } else {
                victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,NagaRoar.FLINCH_TICKS,3,false,true));
                Vec3 push = roarOrigin.subtract(victim.position()); victim.knockback(.35,push.x,push.z); victim.hurtMarked = true;
            }
        }
        double height = roarOrigin.y - naga.getY();
        if (age % 2 == 0 && radius > height) for (int i = 0; i < 24; i++) {
            double r = Math.sqrt(radius*radius-height*height), angle = i*Math.PI/12;
            double x = roarOrigin.x+Math.cos(angle)*r, z = roarOrigin.z+Math.sin(angle)*r;
            double floor = NagaTerrain.floor(naga,x,z,naga.getY());
            if (Double.isFinite(floor)) level.sendParticles(ParticleTypes.CLOUD,x,floor+.15,z,1,.1,.06,.1,.02);
        }
    }
    private void hitTargets() {
        if (previous.size() != poses.size() || reaction) return;
        if (strikeId != action.strike(age)) { contacts.clear(); strikeId = action.strike(age); }
        int first = action == NagaAction.TAIL ? Math.max(8,count()-3) : 0, end = action == NagaAction.TAIL ? count() : 0;
        for (int part = first; part <= end; part++) {
            AABB area = bounds(NagaDimensions.box(previous.get(part),part,true))
                    .minmax(bounds(NagaDimensions.box(poses.get(part),part,true))).inflate(.25);
            for (LivingEntity victim : naga.level().getEntitiesOfClass(LivingEntity.class,area)) {
                if (!validTarget(victim) || contacts.contains(victim.getUUID())) continue;
                int samples = Math.max(4,(int)Math.ceil(previous.get(part).center().distanceTo(poses.get(part).center())/.25));
                for (int s = 0; s <= samples; s++) {
                    PartPose p = interpolatePart(previous.get(part),poses.get(part),s/(double)samples,part);
                    if (NagaDimensions.box(p,part,true).intersects(axisBox(victim.getBoundingBox())) && visible(p.center(),victim)) {
                        contacts.add(victim.getUUID()); hit = true; strike(victim,p.center(),action.damage); break;
                    }
                }
                if (reaction) return;
            }
        }
    }
    private boolean visible(Vec3 from, LivingEntity victim) {
        return naga.level().clip(new ClipContext(from,victim.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,naga)).getType() == HitResult.Type.MISS;
    }
    boolean block(LivingEntity victim, Vec3 source) {
        Vec3 direction = source.subtract(victim.position()).multiply(1,0,1).normalize();
        if (!victim.isBlocking() || victim.getViewVector(1).multiply(1,0,1).normalize().dot(direction) <= 0) return false;
        victim.playSound(SoundEvents.SHIELD_BLOCK,1,1); return true;
    }
    private void strike(LivingEntity victim, Vec3 source, float damage) {
        if (block(victim,source)) {
            if (action == NagaAction.BITE || action == NagaAction.DOUBLE_BITE || action == NagaAction.CHARGE) stagger();
            return;
        }
        victim.hurt(new DamageSource(naga.damageSources().mobAttack(naga).typeHolder(),naga,naga,source),damage);
    }
    public void scaleHit(LivingEntity victim, Vec3 source, int burst) {
        if (validTarget(victim) && visible(source,victim) && scaleContacts.add(burst+":"+victim.getUUID())) strike(victim,source,4);
    }
    public boolean hurtPart(DamageSource source, float amount, int index) {
        if (!(naga.level() instanceof ServerLevel level)||dismembered||index<0||index>=count()||amount<=0||!Float.isFinite(amount))return false;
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
        if(tail.hurt(index,Math.max(0,before-naga.getHealth())/.08F,naga.getMaxHealth())&&naga.isAlive()&&original.size()>index+1){
            int oldLast=original.size()-1,destroyed=index+1;
            float durability=NagaTailState.threshold(naga.getMaxHealth());
            if(index>=10){
                if(destroyed<oldLast&&NagaRemnant.spawn(level,naga.getUUID(),destroyed+1,oldLast,
                        original.subList(destroyed+1,original.size()),true,false,Math.max(24,naga.getMaxHealth()*.18F),durability)==null){
                    tail.restore(oldCount,oldDamage);return true;
                }
                NagaSeverEffects.burst(level,original.get(destroyed).center());
                poses=List.copyOf(original.subList(0,index+1));previous=poses;stagger();applyBody();
            }else{
                float reserve=Math.max(naga.getHealth(),naga.getMaxHealth()*.75F);
                var front=NagaRemnant.spawn(level,naga.getUUID(),0,index,original.subList(0,index+1),false,true,
                        reserve*(index+1)/oldLast,durability);
                var rear=destroyed<oldLast?NagaRemnant.spawn(level,naga.getUUID(),destroyed+1,oldLast,
                        original.subList(destroyed+1,original.size()),true,false,reserve*(oldLast-destroyed)/oldLast,durability):null;
                if(front==null||destroyed<oldLast&&rear==null){
                    for(var fragment:new NagaRemnant[]{front,rear})if(fragment!=null){NagaRemnantLedger.get(level).remove(naga.getUUID(),fragment.getUUID());fragment.discard();}
                    tail.restore(oldCount,oldDamage);return true;
                }
                NagaSeverEffects.burst(level,original.get(destroyed).center());
                poses=List.copyOf(original.subList(0,index+1));previous=poses;enterDismembered();
            }
        }
        return hurt;
    }
    private void enterDismembered(){
        cleanUp();dismembered=true;action=NagaAction.IDLE;age=0;sequence++;reaction=recovering=false;fan=0;
        naga.setInvisible(true);naga.setHealth(1);naga.setTarget(null);stopMovement();
        if(naga.level() instanceof ServerLevel level)completionMaximum=Math.max(1,NagaRemnantLedger.get(level).maximum(naga.getUUID()));
        applyBody();if(hasPose())NagaNetwork.sync(naga);
    }
    /** Called before TF's death side effects, so courtyard completion and loot remain deferred. */
    public boolean deferDeath(DamageSource source){
        if(completingEncounter||!(naga.level() instanceof ServerLevel level)||NagaRemnantLedger.get(level).remaining(naga.getUUID())==0)return false;
        if(source.getEntity() instanceof ServerPlayer p)NagaRemnantLedger.get(level).credit(naga.getUUID(),p.getUUID());
        enterDismembered();return true;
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
    }
    public void loadTail(CompoundTag tag) {
        air.end();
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
        action = NagaAction.IDLE; age = 0; recovering = reaction = false; lastRoot = null;
    }
    public Optional<Vec3> ray(int part, Vec3 from, Vec3 to) {
        if(dismembered)return Optional.empty();
        if (part < 0 || part >= poses.size()) return Optional.empty();
        if(subterranean()&&poses.get(part).center().y<naga.getY()-1)return Optional.empty();
        var t = NagaDimensions.box(poses.get(part),part,false).raycast(new Vector3d(from.x,from.y,from.z),new Vector3d(to.x,to.y,to.z));
        return t.isPresent() ? Optional.of(from.lerp(to,t.getAsDouble())) : Optional.empty();
    }
    public void receive(long tick, int sequence, NagaAction action, int age, int count, List<PartPose> poses,
                        boolean recovering, boolean enraged, Vec3 roarOrigin, double jaw,double fan,boolean dismembered) {
        if (tick <= lastServerTick) return;
        lastServerTick = tick; previous = this.poses; previousAction = this.action; previousAge = this.age; previousJaw = this.jaw;
        this.sequence = sequence; this.action = action; this.age = age; this.poses = List.copyOf(poses);
        this.recovering = recovering; this.enraged = enraged; this.roarOrigin = roarOrigin; this.jaw = jaw; receivedAt = naga.tickCount;
        this.previousFan=this.fan;this.fan=fan;
        this.dismembered=dismembered;
        tail.restore(count,new float[12]); applyBody();
    }
    private void applyBody() {
        var parts = naga.getParts(); if (parts == null) return;
        for (int i = 0; i < parts.length; i++) if (parts[i] instanceof NagaSegment part) {
            if (dismembered||i >= count() || i+1 >= poses.size()) { if (part.getBbWidth() > 0) part.deactivate(); continue; }
            var p = poses.get(i+1);
            part.setPos(p.center().x,p.center().y-NagaDimensions.height(i+1),p.center().z);
            if (part.getBbWidth() == 0) part.activate();
            part.setBoundingBox(bounds(NagaDimensions.box(p,i+1,false)));
        }
    }
    public void cleanUp() { air.end();for (var scale : scales) scale.discard(); scales.clear(); contacts.clear(); scaleContacts.clear(); }
    public static AABB bounds(OrientedBox box) {
        Vector3d min = box.boundsMin(), max = box.boundsMax(); return new AABB(min.x,min.y,min.z,max.x,max.y,max.z);
    }
    private static OrientedBox axisBox(AABB box) {
        return OrientedBox.axisAligned(new Vector3d(box.minX,box.minY,box.minZ),new Vector3d(box.maxX,box.maxY,box.maxZ));
    }
}
