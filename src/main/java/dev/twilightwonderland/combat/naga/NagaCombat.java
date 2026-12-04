package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.combat.collision.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3f;
import twilightforest.entity.boss.Naga;
import twilightforest.entity.boss.NagaSegment;

import java.util.*;

public final class NagaCombat {
    public record PartPose(Vec3 center, float yaw, float pitch, float roll) {
        public PartPose(Vec3 center, float yaw, float pitch) { this(center, yaw, pitch, 0); }
        public PartPose lerp(PartPose other, double f) {
            return NagaPoseSolver.interpolate(this,other,f);
        }
        public OrientedBox box(double halfSize) {
            return new OrientedBox(vector(center), new Vector3d(halfSize),
                    new Quaterniond().rotationY(Math.toRadians(-yaw)).rotateX(Math.toRadians(pitch)).rotateZ(Math.toRadians(roll)));
        }
    }

    private final Naga naga;
    private final NagaLocomotion locomotion = new NagaLocomotion();
    private NagaAction action = NagaAction.IDLE, previousAction = NagaAction.IDLE;
    private int age, idleTicks = 20, count = 12, coilCooldown, scatterCooldown, staggerCooldown;
    private int pathCooldown, decisionCooldown;
    private Vec3 pathTarget;
    private float facing, headDamage;
    private boolean bodyDamage;
    private Vec3 aim = Vec3.ZERO;
    private AttackContacts contacts = new AttackContacts();
    private List<PartPose> poses = List.of(), previousPoses = List.of(), transition = List.of();
    private final List<ResonantScale> scales = new ArrayList<>();
    private int sequence;
    private boolean receivedPose;
    private final NagaPoseTimeline poseTimeline=new NagaPoseTimeline();
    private final NagaTailState tail = new NagaTailState();
    public record DetachedTail(int first, List<PartPose> poses, List<Double> floors, long born) {}
    private final List<DetachedTail> detached = new ArrayList<>();
    private AttackContacts scaleContacts = new AttackContacts();
    private int scaleSequence = -1;
    private NagaBurrow.Plan burrowPlan;
    private Vec3 burrowOrigin = Vec3.ZERO, burrowLanding = Vec3.ZERO;
    private List<PartPose> launchPose = List.of();
    private int airAttempts, airCooldown, reachCount = -1;
    private double standingReach;
    private boolean flightGravity, ownsGravity;
    private LivingEntity grabbed;
    private boolean grabAttempted, holding;
    private float diveFacing;
    private record FlightFrame(Vec3 root,List<PartPose> parts) {}
    private final ArrayDeque<FlightFrame> flightHistory=new ArrayDeque<>();
    private final ArrayDeque<FlightFrame> digHistory=new ArrayDeque<>();
    private final ArrayDeque<FlightFrame> poseRecovery=new ArrayDeque<>();
    private boolean rewinding;
    private boolean emerging;
    private Vec3 flightStepRoot=Vec3.ZERO;
    private Vec3 lastPosedRoot;
    public boolean holding() { return naga.level().isClientSide ? holding : grabbed != null; }
    public LivingEntity grabbedEntity() { return grabbed; }
    public Vec3 mouthPosition(Entity rider, float partial) {
        var parts=naga.level().isClientSide?renderPoses(partial):poses;
        if(parts.isEmpty())return naga.position().add(0,2,0);
        PartPose head=parts.get(0);
        Vector3d offset=NagaPoseSolver.orientation(head).transform(new Vector3d(0,-0.35,1.8));
        return head.center().add(offset.x,offset.y-rider.getBbHeight()*0.5,offset.z);
    }
    private String burrowFailure = "";
    public String burrowFailure() { return burrowFailure; }
    public Vec3 burrowOrigin() { return burrowOrigin; }
    public Vec3 burrowTarget() { return aim; }
    public Vec3 burrowLanding() { return burrowLanding; }
    public boolean underground() { return submerged(0); }
    private boolean submerged(int part) {
        return action.burrow() && part < poses.size()
                && NagaDimensions.box(poses.get(part),part,false).boundsMax().y <= burrowOrigin.y + 0.1;
    }
    public boolean needsAirAttack(LivingEntity target) {
        return elevatedTarget(target) && target.getY() < naga.getY() + 40
                && target.position().subtract(naga.position()).horizontalDistanceSqr() < 32 * 32;
    }
    private boolean elevatedTarget(LivingEntity target) {
        if (reachCount != count) { reachCount = count; standingReach = NagaBurrow.reachHeight(count); }
        return validTarget(target) && target.getY() > naga.getY() + standingReach;
    }

    public NagaCombat(Naga naga) { this.naga = naga; }
    public NagaAction action() { return action; }
    public int age() { return age; }
    public int count() { return count; }
    public int sequence() { return sequence; }
    public boolean busy() { return action != NagaAction.IDLE; }
    /** Navigation, MoveControl and travel must agree on who moves the root this tick. */
    private void stopMovement() {
        naga.getNavigation().stop();
        pathTarget = null;
        pathCooldown = 0;
        if (naga.getMoveControl() instanceof NagaMoveControl control) control.stop(action.burrow());
    }
    public boolean bodyDamage() { return bodyDamage; }
    public List<PartPose> poses() { return poses; }
    public List<PartPose> renderPoses(float partial) {
        if(naga.level().isClientSide) {
            var frame=poseTimeline.sample(naga.tickCount+partial);
            if(frame!=null)return frame.poses();
        }
        if (previousPoses.size() != poses.size()) return poses;
        return NagaPoseSolver.interpolateChain(previousPoses,poses,partial,poses.size());
    }
    public NagaAction renderAction(float partial) {
        var frame=poseTimeline.sample(naga.tickCount+partial);
        return frame==null?action:frame.action();
    }
    public double renderAge(float partial) {
        var frame=poseTimeline.sample(naga.tickCount+partial);
        return frame==null?age+partial:frame.age();
    }
    public NagaTailState tail() { return tail; }
    public List<DetachedTail> detachedTails() {
        detached.removeIf(piece -> naga.level().getGameTime() - piece.born() >= 100);
        return List.copyOf(detached);
    }
    public static int phase(int segments) { return segments >= 9 ? 0 : segments >= 6 ? 1 : 2; }
    public boolean validTarget(LivingEntity target) {
        return target != null && target.isAlive() && target.level() == naga.level()
                && !target.isSpectator() && !(target instanceof Player p && p.isCreative())
                && naga.areSelfAndTargetInHome(target) && naga.distanceToSqr(target) <= 80 * 80;
    }
    public void saveTail(CompoundTag root) {
        if (ownsGravity) root.putBoolean("NoGravity", flightGravity);
        CompoundTag saved = new CompoundTag();
        saved.putInt("Version", 1);
        saved.putInt("Count", tail.count());
        ListTag damage = new ListTag();
        for (float value : tail.damageSnapshot()) damage.add(FloatTag.valueOf(value));
        saved.put("Damage", damage);
        root.put("TwilightWonderlandTail", saved);
    }
    public void loadTail(CompoundTag root) {
        CompoundTag saved = root.getCompound("TwilightWonderlandTail");
        ListTag damage = saved.getList("Damage", Tag.TAG_FLOAT);
        float[] values = new float[Math.min(12, damage.size())];
        for (int i = 0; i < values.length; i++) values[i] = damage.getFloat(i);
        tail.restore(saved.contains("Count", Tag.TAG_INT) ? saved.getInt("Count") : 12, values);
        count = tail.count();
    }
    public void cancel() {
        contacts.cancel();
        cleanUp();
        stopMovement();
        naga.setCharging(false);
        naga.setDazed(false);
        if (action != NagaAction.IDLE) start(NagaAction.IDLE);
        idleTicks = Math.max(idleTicks, 20);
    }
    public void stagger() {
        if (!naga.isAlive()) return;
        start(NagaAction.STAGGER);
        staggerCooldown = 100;
        headDamage = 0;
        naga.setDazed(true);
        naga.playSound(SoundEvents.SHIELD_BLOCK, 1.7F, 0.65F);
    }
    public boolean hurtPart(DamageSource source, float amount, int part) {
        if (naga.level().isClientSide || part < 0 || part >= count || submerged(part + 1) || naga.isDeadOrDying()) return false;
        float before = naga.getHealth();
        boolean previousBodyDamage = bodyDamage;
        boolean accepted;
        bodyDamage = true;
        try { accepted = naga.hurt(source, amount * 2 / 3); }
        finally { bodyDamage = previousBodyDamage; }
        // Armor, invulnerability frames and cancelled damage must not secretly sever a tail.
        if (accepted && naga.isAlive() && tail.hurt(part, Math.max(0, before - naga.getHealth()), naga.getMaxHealth())) {
            count = tail.count();
            // Invalidate removed targets immediately, including a second hit in this same tick.
            if (poses.size() > count + 1) poses = List.copyOf(poses.subList(0, count + 1));
            previousPoses = poses;
            applyBody();
            stagger();
            naga.playSound(SoundEvents.BONE_BLOCK_BREAK, 1.8F, 0.7F);
            NagaNetwork.sync(naga);
        }
        return accepted;
    }
    public void onHeadDamage(float actualAmount) {
        if (bodyDamage || !busy() || action == NagaAction.STAGGER || staggerCooldown > 0) return;
        headDamage += actualAmount;
        if (headDamage >= Math.max(6, naga.getMaxHealth() * 0.045F)) stagger();
    }
    public void start(NagaAction next) {
        if (action.burrow() && !next.burrow()) airCooldown = Math.max(airCooldown, next == NagaAction.IDLE ? 70 : 100);
        if(action.burrow()&&!next.burrow())emerging=true;
        if(action.burrow() && !next.burrow() && age<NagaBurrow.LAUNCH && !digHistory.isEmpty()) {
            poseRecovery.clear();
            poseRecovery.addAll(digHistory);
        }
        if(action.burrow() && !next.burrow() && age>=NagaBurrow.LAND && underground() && burrowPlan!=null) {
            // Once inside the landing shaft, finish emerging there. Replaying the entry history
            // here would teleport the snake back to the original take-off point.
            poseRecovery.clear();
            List<PartPose> recovery=poses;
            for(int tick=age+1;tick<=NagaBurrow.END;tick++) {
                var source=tick<NagaBurrow.EMERGE?burrowPlan.poses(tick,count):NagaBurrowMotions.recover(burrowPlan,tick,count);
                var solved=NagaPoseSolver.solve(source,tick==NagaBurrow.EMERGE&&fullyBuried(recovery)?List.of():recovery);
                if(!NagaTerrain.sweepClear(naga,recovery,solved,burrowOrigin,burrowLanding,true))break;
                poseRecovery.addFirst(new FlightFrame(naga.position(),solved));
                recovery=solved;
            }
        }
        releaseGrab(false);
        if (ownsGravity) {
            naga.setNoGravity(flightGravity);
            ownsGravity = false;
        }
        contacts.cancel();
        contacts = new AttackContacts();
        transition = poses;
        previousAction = action;
        action = next;
        age = 0;
        if (next == NagaAction.IDLE) locomotion.reset(naga.position(), poses,
                !poses.isEmpty() && !previousAction.burrow() && !emerging && poseRecovery.isEmpty());
        decisionCooldown = 0;
        sequence++;
        rewinding=false;
        headDamage = 0;
        stopMovement();
        naga.setCharging(false);
        naga.setDazed(next == NagaAction.STAGGER);
        facing = naga.getYRot();
        LivingEntity target = naga.getTarget();
        if (target != null && next != NagaAction.STAGGER && !next.burrow()
                && !(next==NagaAction.IDLE && previousAction.burrow())) {
            Vec3 delta = target.position().subtract(naga.position());
            facing = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
            aim = target.position();
        }
        if (next.burrow()) {
            burrowFailure = "";
            diveFacing=poses.isEmpty()?naga.getYRot():poses.get(0).yaw();
            // The dig starts under the current visible head, with its existing world heading.
            // Root locomotion and launch targeting never rotate the entry pose a second time.
            burrowOrigin = poses.isEmpty()?naga.position():new Vec3(poses.get(0).center().x,naga.getY(),poses.get(0).center().z);
            burrowLanding = burrowOrigin;
            burrowPlan = null;
            launchPose = poses.isEmpty()?NagaBurrowMotions.rest(naga.position(),diveFacing,count):poses;
            grabAttempted=false;
            flightHistory.clear();
            digHistory.clear();
            poseRecovery.clear();
            emerging=false;
            flightGravity = naga.isNoGravity();
            ownsGravity = true;
            naga.setNoGravity(true);
            naga.setDeltaMovement(Vec3.ZERO);
        }
        if (next == NagaAction.COIL) coilCooldown = 240;
        if (next == NagaAction.SCATTER) scatterCooldown = 100;
        if (next != NagaAction.IDLE && next != NagaAction.STAGGER)
            naga.playSound(twilightforest.init.TFSounds.NAGA_RATTLE.get(), 1.3F, 1.0F);
    }

    public void tickDecision() {
        if (naga.level().isClientSide) return;
        if (airCooldown > 0) airCooldown--;
        if (pathCooldown > 0) pathCooldown--;
        if(!poseRecovery.isEmpty()){
            stopMovement();naga.setDeltaMovement(Vec3.ZERO);return;
        }
        LivingEntity target = naga.getTarget();
        if (!validTarget(target)) {
            if (action != NagaAction.STAGGER) cancel();
            naga.setTarget(null);
        }
        if (coilCooldown > 0) coilCooldown--;
        if (scatterCooldown > 0) scatterCooldown--;
        if (staggerCooldown > 0) staggerCooldown--;
        if (action == NagaAction.IDLE) {
            if (!validTarget(target)) return;
            tickIdle(target);
            return;
        }
        age++;
        stopMovement();
        naga.setSpeed(0);
        naga.xxa = naga.zza = 0;
        naga.setYRot(facing);
        naga.yBodyRot = naga.yHeadRot = facing;
        if (action.burrow()) {
            tickBurrow(target);
            return;
        }
        if (action == NagaAction.CHARGE && action.active(age)) {
            Vec3 direction = new Vec3(-Mth.sin(facing * Mth.DEG_TO_RAD), 0, Mth.cos(facing * Mth.DEG_TO_RAD));
            Vec3 movement = direction.scale(NagaAttackReach.chargeStep(count));
            if (safeHeadMove(movement)) naga.move(MoverType.SELF, movement);
            else { start(NagaAction.STAGGER); return; }
        }
        if (action == NagaAction.SCATTER && (age == 17 || (age == 25 && count >= 6))) spawnScales();
        if (action == NagaAction.RESONATE && age == 24) {
            for (ResonantScale scale : scales) scale.arm(18, sequence);
            naga.playSound(SoundEvents.WARDEN_SONIC_CHARGE, 1.5F, 1.7F);
        }
        if (action == NagaAction.COIL && age == 65 && count >= 9) {
            if (!coilSpace(target)) { cancel(); return; }
            // The final strike stays at the visible locked location; it does not chase feet.
            aim = aim.with(net.minecraft.core.Direction.Axis.Y, target.getY());
        }
        if (age >= action.duration) {
            if (action == NagaAction.COIL && validTarget(target) && target.position().distanceToSqr(aim) < 25 * NagaDimensions.SCALE * NagaDimensions.SCALE) {
                Vec3 locked = aim;
                start(NagaAction.ERUPT);
                aim = locked;
            } else {
                start(NagaAction.IDLE);
                idleTicks = count <= 5 ? 16 : 24;
            }
        }
    }

    private void tickIdle(LivingEntity target) {
        naga.getLookControl().setLookAt(target, 15, 10);
        double distance = target.position().subtract(naga.position()).horizontalDistance();
        boolean elevated = elevatedTarget(target);
        boolean visible = naga.getSensing().hasLineOfSight(target);
        boolean airReady = needsAirAttack(target) && canBurrowHere();
        if (idleTicks > 0) idleTicks--;
        if (elevated) {
            if (airReady && visible) {
                stopMovement();
                if (idleTicks == 0 && airCooldown == 0)
                    start(NagaBurrow.choose(distance, airAttempts++));
            } else pursue(target, true);
            return;
        }
        if (!visible || distance > 24) {
            pursue(target, false);
            return;
        }
        if (idleTicks > 0) {
            if (distance > 12) pursue(target, false);
            else stopMovement();
            return;
        }
        if (decisionCooldown > 0) {
            decisionCooldown--;
            pursue(target, false);
            return;
        }
        scales.removeIf(Entity::isRemoved);
        float yaw = targetFacing(target);
        if (!scales.isEmpty() && previousAction == NagaAction.SCATTER) start(NagaAction.RESONATE);
        else if (count >= 9 && coilCooldown == 0 && distance < 18 && coilSpace(target)) start(NagaAction.COIL);
        else if (distance > 10 && scatterCooldown == 0 && scales.size() < 8) start(NagaAction.SCATTER);
        else if (previousAction != NagaAction.TAIL && count >= 6
                && NagaAttackReach.canReach(NagaAction.TAIL, count, naga.position(), yaw, target.getBoundingBox())
                && naga.getRandom().nextBoolean()) start(NagaAction.TAIL);
        else if (NagaAttackReach.canReach(NagaAction.BITE, count, naga.position(), yaw, target.getBoundingBox()))
            start(NagaAction.BITE);
        else if (NagaAttackReach.canReach(NagaAction.CHARGE, count, naga.position(), yaw, target.getBoundingBox())
                && chargeLaneClear(yaw)) start(NagaAction.CHARGE);
        else {
            pursue(target, false);
            decisionCooldown = 6;
        }
    }

    private float targetFacing(LivingEntity target) {
        Vec3 delta = target.position().subtract(naga.position());
        return (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
    }

    private void pursue(LivingEntity target, boolean elevated) {
        if (pathCooldown > 0) return;
        Vec3 destination = target.position();
        if (elevated) {
            var floor = NagaTerrain.landing(naga, destination.with(net.minecraft.core.Direction.Axis.Y, naga.getY()),
                    naga.position());
            if (floor.isEmpty()) {
                stopMovement();
                pathCooldown = 20;
                return;
            }
            destination = floor.get();
        } else if (destination.subtract(naga.position()).horizontalDistanceSqr() < 4 * 4) {
            // A target underneath the raised head needs room for a real bite.
            Vec3 away = naga.position().subtract(destination).multiply(1, 0, 1);
            if (away.lengthSqr() < .01)
                away = new Vec3(Mth.sin(naga.getYRot() * Mth.DEG_TO_RAD), 0,
                        -Mth.cos(naga.getYRot() * Mth.DEG_TO_RAD));
            destination = destination.add(away.normalize().scale(6));
        }
        if (naga.isRestrictionPointValid(naga.level().dimension())) {
            BlockPos home = naga.getRestrictionPoint().pos();
            destination = new Vec3(Mth.clamp(destination.x, home.getX() - 40, home.getX() + 40),
                    destination.y, Mth.clamp(destination.z, home.getZ() - 40, home.getZ() + 40));
        }
        // Do not reset navigation's stuck timer every tick, or discard a useful detour
        // merely because the player moved a fraction of a block.
        if (!naga.getNavigation().isDone() && !naga.getNavigation().isStuck()
                && pathTarget != null && pathTarget.distanceToSqr(destination) < 4) return;
        boolean moved = naga.getNavigation().moveTo(destination.x, destination.y, destination.z, .65);
        pathTarget = destination;
        pathCooldown = moved ? 10 : 20;
    }

    private boolean chargeLaneClear(float yaw) {
        Vec3 direction = new Vec3(-Mth.sin(yaw * Mth.DEG_TO_RAD), 0, Mth.cos(yaw * Mth.DEG_TO_RAD));
        for (int tick = 1; tick <= NagaAction.CHARGE.activeEnd - NagaAction.CHARGE.activeStart; tick++) {
            Vec3 movement = direction.scale(tick * NagaAttackReach.chargeStep(count));
            if (!safeHeadMove(movement)) return false;
            AABB floor = naga.getBoundingBox().move(movement).deflate(.1)
                    .setMaxY(naga.getY() + .1).setMinY(naga.getY() - .6);
            if (!naga.level().getBlockCollisions(naga, floor).iterator().hasNext()) return false;
        }
        return true;
    }

    private boolean canBurrowHere() {
        BlockPos ground = naga.blockPosition().below();
        var state = naga.level().getBlockState(ground);
        return state.isSolidRender(naga.level(), ground) && state.getDestroySpeed(naga.level(), ground) >= 0
                && naga.level().getFluidState(ground).isEmpty();
    }

    private void tickBurrow(LivingEntity target) {
        naga.setDeltaMovement(Vec3.ZERO);
        if(rewinding){rewindFlight();return;}
        if (age < NagaBurrow.LOCK && validTarget(target)) aim = target.getBoundingBox().getCenter();
        if (age == NagaBurrow.LOCK) {
            if (!validTarget(target)) { abortBurrow("target lost before lock"); return; }
            Vec3 drift = target.getDeltaMovement().multiply(8, 0, 8);
            if (drift.length() > 5) drift = drift.normalize().scale(5);
            aim = aim.add(drift);
            Vec3 delta = aim.subtract(burrowOrigin).multiply(1, 0, 1);
            aim = new Vec3(burrowOrigin.x + delta.x, aim.y, burrowOrigin.z + delta.z);
            Vec3 direction = delta.lengthSqr() < 1
                    ? new Vec3(-Mth.sin(diveFacing*Mth.DEG_TO_RAD),0,Mth.cos(diveFacing*Mth.DEG_TO_RAD))
                    : delta.normalize();
            // Give the crest room to bend over, especially when the target is directly overhead.
            Vec3 end = burrowOrigin.add(delta).add(direction.scale(Math.max(8,14-delta.length()*.2)));
            var floor = NagaTerrain.landing(naga,end,burrowOrigin);
            if (floor.isEmpty()) { abortBurrow("no supported landing area"); return; }
            burrowLanding = floor.get();
            if (Math.abs(burrowLanding.y - burrowOrigin.y) > 6
                    || !naga.level().hasChunkAt(BlockPos.containing(burrowLanding))
                    || (naga.getRestrictionPoint() != null
                    && (Math.abs(burrowLanding.x - naga.getRestrictionPoint().pos().getX()) > 38
                    || Math.abs(burrowLanding.z - naga.getRestrictionPoint().pos().getZ()) > 38))) {
                abortBurrow("landing outside courtyard or elevation limit"); return;
            }
            burrowPlan = new NagaBurrow.Plan(burrowOrigin, aim, burrowLanding, action, diveFacing);
            if(!routeClear(burrowPlan,NagaBurrow.LAUNCH,NagaBurrow.END)){abortBurrow("body path obstructed: "+burrowFailure);return;}
            naga.playSound(SoundEvents.WARDEN_DIG, 2, 0.7F);
        }
        if(age>NagaBurrow.LOCK && age<NagaBurrow.LAUNCH-6 && validTarget(target) && age%2==0) {
            Vec3 prediction=target.getBoundingBox().getCenter().add(target.getDeltaMovement().scale(Math.min(8,NagaBurrow.PEAK-age)));
            Vec3 change=prediction.subtract(aim);
            if(change.length()>0.5)change=change.normalize().scale(0.5);
            Vec3 candidate=aim.add(change);
            if(candidate.subtract(burrowOrigin).horizontalDistanceSqr()<32*32 && candidate.y<burrowOrigin.y+40) {
                var nextPlan=new NagaBurrow.Plan(burrowOrigin,candidate,burrowLanding,action,diveFacing);
                if(change.lengthSqr()>.0025&&routeClear(nextPlan,NagaBurrow.LAUNCH,NagaBurrow.END)){
                    aim=candidate;burrowPlan=nextPlan;
                }
            }
        }
        if(age>=NagaBurrow.LOCK && age<NagaBurrow.LAUNCH && burrowPlan!=null) {
            // Reposition the root while fully underground, through ordinary collision-aware
            // movement. The visible/source dig remains in the captured world coordinate frame.
            Vec3 next=naga.position().lerp(burrowOrigin,1.0/Math.max(1,NagaBurrow.LAUNCH-age));
            naga.move(MoverType.SELF,next.subtract(naga.position()));
        }
        if (age >= NagaBurrow.LAUNCH && age <= NagaBurrow.LAND && burrowPlan != null) {
            flightStepRoot=naga.position();
            Vec3 next = burrowPlan.anchor(age);
            Vec3 movement = next.subtract(naga.position());
            naga.move(MoverType.SELF, movement);
            if (naga.position().distanceToSqr(next) > 0.36) { retreat("root movement blocked at " + age); return; }
            naga.setDeltaMovement(Vec3.ZERO);
        }
        if (age == NagaBurrow.LAUNCH) {
            naga.playSound(SoundEvents.GENERIC_EXPLODE, 2.2F, 0.7F);
            groundBurst(burrowOrigin, true);
        }
        if (age < NagaBurrow.LAUNCH && age % 4 == 0) groundBurst(burrowOrigin, false);
        if (age >= action.duration) {
            start(NagaAction.IDLE);
            idleTicks = 14;
        }
    }
    private boolean routeClear(NagaBurrow.Plan plan,int start,int end) {
        Vec3 previous=plan.anchor(start);
        List<PartPose> before=plan.poses(start,count);
        for(int tick=start;tick<=end;tick++){
            Vec3 next=plan.anchor(tick);
            AABB box=new AABB(next.x-2,next.y+.08,next.z-2,next.x+2,next.y+6,next.z+2);
            if(!naga.level().hasChunkAt(BlockPos.containing(next)) ||
                    naga.level().getBlockCollisions(naga,box.minmax(box.move(previous.subtract(next)))).iterator().hasNext())return false;
            var source=tick<NagaBurrow.EMERGE?plan.poses(tick,count):NagaBurrowMotions.recover(plan,tick,count);
            List<PartPose> parts=NagaPoseSolver.solve(source,tick==NagaBurrow.EMERGE?List.of():before);
            int blocked=NagaTerrain.blockedSection(naga,before,parts,burrowOrigin,plan.landing(),true);
            if(blocked>=0){burrowFailure="tick="+tick+" part="+blocked+" point="+parts.get(blocked).center();return false;}
            before=parts;previous=next;
        }
        return true;
    }
    private void retreat(String reason) {
        burrowFailure=reason;
        contacts.cancel();
        releaseGrab(false);
        grabAttempted=true;
        if(flightHistory.isEmpty()){stagger();return;}
        rewinding=true;
    }
    private void rewindFlight() {
        if(flightHistory.isEmpty()){stagger();return;}
        FlightFrame back=flightHistory.removeLast();
        if(!NagaTerrain.sweepClear(naga,poses,back.parts,burrowOrigin,burrowLanding,true)){
            // A newly placed obstruction can also block the return route.
            // Stop and restore gravity rather than teleport through that block.
            stagger();return;
        }
        naga.move(MoverType.SELF,back.root.subtract(naga.position()));
        previousPoses=poses;
        poses=back.parts;
        naga.setDeltaMovement(Vec3.ZERO);
    }
    private void abortBurrow(String reason) {
        burrowFailure = reason;
        stagger();
    }

    private void groundBurst(Vec3 ground, boolean eruption) {
        if (!(naga.level() instanceof ServerLevel level)) return;
        BlockPos block = BlockPos.containing(ground.add(0, -0.2, 0));
        var material = level.getBlockState(block);
        double radius = eruption ? 3.8 : 1.2 + Math.min(age, NagaBurrow.LAUNCH) / 22.0;
        int shards = eruption ? 20 : 7;
        for (int i = 0; i < shards; i++) {
            double angle = i * Math.PI * 2 / shards;
            double x = ground.x + Math.cos(angle) * radius, z = ground.z + Math.sin(angle) * radius;
            if (!material.isAir())
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, material),
                        x, ground.y + (eruption ? 0.7 : 0.1), z, eruption ? 5 : 1, 0.18, eruption ? 1.2 : 0.08, 0.18, eruption ? 0.6 : 0.02);
            level.sendParticles(new DustParticleOptions(new Vector3f(0.40F, 0.33F, 0.22F), eruption ? 2.5F : 1.2F),
                    x, ground.y + 0.15, z, eruption ? 3 : 1, 0.35, 0.2, 0.35, 0.02);
        }
        if (eruption) level.sendParticles(ParticleTypes.CLOUD, ground.x, ground.y + 0.3, ground.z, 45, 3, 0.7, 3, 0.12);
    }

    private boolean safeHeadMove(Vec3 movement) {
        Vec3 destination = naga.position().add(movement);
        return naga.level().hasChunkAt(BlockPos.containing(destination))
                && (naga.getRestrictionPoint() == null || Math.abs(destination.x - naga.getRestrictionPoint().pos().getX()) < 43
                && Math.abs(destination.z - naga.getRestrictionPoint().pos().getZ()) < 43)
                && naga.level().noCollision(naga, naga.getBoundingBox().move(movement).deflate(0.01))
                && (poses.isEmpty() || naga.level().noCollision(naga, bounds(NagaDimensions.box(
                        new PartPose(poses.get(0).center().add(movement), poses.get(0).yaw(), poses.get(0).pitch()), 0, false))));
    }
    private boolean coilSpace(LivingEntity target) {
        if (!validTarget(target) || Math.abs(target.getY() - naga.getY()) > 1.5) return false;
        Vec3 center = target.position();
        for (int i = 0; i < 16; i++) {
            double angle = i * Math.PI * 2 / 16;
            BlockPos p = BlockPos.containing(center.add(Math.cos(angle) * 5 * NagaDimensions.SCALE, 0, Math.sin(angle) * 5 * NagaDimensions.SCALE));
            if (!naga.level().hasChunkAt(p) || !naga.level().getBlockState(p.below()).isSolidRender(naga.level(), p.below())
                    || !naga.level().noCollision(new AABB(p).inflate(0.8 * NagaDimensions.SCALE, 0, 0.8 * NagaDimensions.SCALE)
                    .expandTowards(0, 3 * NagaDimensions.SCALE, 0))) return false;
            if (naga.getRestrictionPoint() != null && (Math.abs(p.getX() - naga.getRestrictionPoint().pos().getX()) > 40
                    || Math.abs(p.getZ() - naga.getRestrictionPoint().pos().getZ()) > 40)) return false;
        }
        return true;
    }
    private void spawnScales() {
        if (!(naga.level() instanceof ServerLevel level) || !validTarget(naga.getTarget())) return;
        scales.removeIf(Entity::isRemoved);
        for (int side : new int[]{-1, 1}) {
            if (scales.size() >= 12) break;
            Vec3 target = naga.getTarget().position().add(side * 2 * NagaDimensions.SCALE, 0,
                    (age == 17 ? 1.5 : -1.5) * NagaDimensions.SCALE);
            ResonantScale scale = new ResonantScale(NagaEntities.SCALE.get(), level);
            scale.setOwner(naga);
            Vec3 origin = poses.isEmpty() ? naga.position().add(0, 2, 0) : poses.get(poses.size() - 1).center;
            scale.moveTo(origin.x, origin.y + 0.5, origin.z, 0, 0);
            scale.launch(target.add(0, 0.2, 0));
            level.addFreshEntity(scale);
            scales.add(scale);
        }
    }
    public void cleanUp() {
        contacts.cancel();
        releaseGrab(false);
        for (ResonantScale scale : scales) scale.discard();
        scales.clear();
        if (ownsGravity) {
            naga.setNoGravity(flightGravity);
            ownsGravity = false;
        }
    }
    public void scaleHit(LivingEntity victim, Vec3 origin, int burst) {
        if (!attackable(victim)) return;
        if (scaleSequence != burst) { scaleSequence = burst; scaleContacts = new AttackContacts(); }
        if (!scaleContacts.resolve("resonance", victim.getUUID())) return;
        if (naga.level().clip(new ClipContext(origin, victim.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, naga)).getType() != HitResult.Type.MISS) return;
        if (victim.hurt(new DamageSource(naga.damageSources().mobAttack(naga).typeHolder(), naga, naga, origin), 4))
            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 12, 1));
    }

    /** Called once after vanilla root movement. The old part tick's contact damage is disabled. */
    public void updateBody() {
        if (naga.level().isClientSide) { if (hasPose()) applyBody(); return; }
        if (!naga.isAlive()) { cleanUp(); return; }
        if(!action.burrow()&&naga.isVehicle())naga.ejectPassengers();
        if (action == NagaAction.IDLE) age++;
        previousPoses = poses;
        if(!poseRecovery.isEmpty()){
            FlightFrame frame=poseRecovery.removeLast();
            List<PartPose> restored=frame.parts.subList(0,Math.min(count+1,frame.parts.size()));
            // Entry cancellation uses recorded frames; landing cancellation uses the validated
            // local emergence. Both stay in the intended tunnel instead of snapping to idle.
            poses=List.copyOf(restored);
            naga.move(MoverType.SELF,frame.root.subtract(naga.position()));
            lastPosedRoot=naga.position();
            applyBody();NagaNetwork.sync(naga);return;
        }
        if (action.burrow()) {
            if(rewinding) {
                applyBody();NagaNetwork.sync(naga);return;
            }
            updateBurrowBody();
            applyBody();
            if (!rewinding && previousPoses.size() == poses.size() && age < NagaBurrow.PEAK+6) tryGrabFirst();
            updateGrab();
            NagaNetwork.sync(naga);
            lastPosedRoot=naga.position();
            return;
        }
        float yaw = busy() ? facing : naga.getYRot();
        List<PartPose> world = NagaMotions.worldPoses(action,
                action == NagaAction.IDLE ? (naga.tickCount % 90) / 90.0 : age / (double) action.duration,
                count, naga.position(), yaw);
        if (action == NagaAction.IDLE) world = locomotion.desired(naga.position(), world, previousPoses);
        List<PartPose> next = new ArrayList<>();
        for (int i = 0; i <= count; i++) {
            PartPose pose = world.get(i);
            if (action == NagaAction.COIL && count >= 9) {
                double progress = Mth.clamp(age / 35.0, 0, 1);
                double arc = Math.PI * 1.58;
                double radius = Math.min(4.3, count * 1.85 / arc) * NagaDimensions.SCALE;
                double angle = Math.toRadians(facing) + 0.6 + (i / (double) count) * arc;
                Vec3 ring = aim.add(Math.cos(angle) * radius, (i < 3 ? 2.5 - i * 0.5 : 1) * NagaDimensions.SCALE, Math.sin(angle) * radius);
                if (i < 3) {
                    double bite = age < 68 ? Mth.clamp((age - 60) / 8.0, 0, 1)
                            : Mth.clamp((82 - age) / 7.0, 0, 1);
                    ring = ring.lerp(aim.add(0, 1.4 * NagaDimensions.SCALE, 0), bite * (3 - i) / 4.0);
                }
                // Tail-to-head tangent for the visible +Z-facing segment.
                pose = pose.lerp(new PartPose(ring, (float) (Math.toDegrees(angle) - 180), 0), progress);
            }
            if (action == NagaAction.ERUPT) {
                // The visible head and its attack share the same fixed, warned ground point.
                Vec3 offset = aim.subtract(naga.position());
                pose = new PartPose(pose.center.add(offset.x, offset.y, offset.z), pose.yaw, pose.pitch);
            }
            if (age < 10 && transition.size() > i) pose = transition.get(i).lerp(pose, smooth(age / 10.0));
            next.add(pose);
        }
        List<PartPose> solved=NagaTerrain.solveGround(naga,next,previousPoses);
        boolean clearMotion = previousPoses.isEmpty()
                || NagaTerrain.sweepClear(naga,previousPoses,solved,burrowOrigin,burrowLanding,emerging);
        if(!clearMotion){
            poses=previousPoses;
            if(lastPosedRoot!=null)naga.move(MoverType.SELF,lastPosedRoot.subtract(naga.position()));
            if (action == NagaAction.IDLE) locomotion.reset(naga.position(), poses, true);
            naga.getNavigation().stop();
            naga.setDeltaMovement(Vec3.ZERO);
        } else poses=solved;
        if(emerging) {
            boolean allClear=true;
            for(int i=0;i<poses.size();i++)if(!NagaTerrain.clear(naga,poses.get(i),i)){allClear=false;break;}
            if(allClear)emerging=false;
        }
        lastPosedRoot=naga.position();
        applyBody();
        if (action == NagaAction.COIL && age > 35) repelFromBody();
        // A rejected pose cannot hit. A later clear pose may resume the same attack,
        // retaining resolved contacts so a pause cannot damage the same victim twice.
        if (clearMotion && previousPoses.size() == poses.size()) hitTargets();
        if (naga.level() instanceof ServerLevel level && (action == NagaAction.ERUPT || action == NagaAction.COIL)
                && age % 4 == 0 && !action.active(age)) {
            level.sendParticles(ParticleTypes.CLOUD, aim.x, aim.y + 0.1, aim.z, 12,
                    1.8 * NagaDimensions.SCALE, 0.05, 1.8 * NagaDimensions.SCALE, 0.01);
        }
        NagaNetwork.sync(naga);
    }
    private void updateBurrowBody() {
        if(age==0){poses=List.copyOf(launchPose.subList(0,count+1));return;}
        if(age<NagaBurrow.LAUNCH)digHistory.addLast(new FlightFrame(naga.position(),poses));
        List<PartPose> source;
        if(burrowPlan==null||age<NagaBurrow.LAUNCH)source=burrowPlan==null?NagaBurrowMotions.enter(launchPose,age,count)
                :NagaBurrowMotions.sequence(launchPose,burrowPlan,age,count);
        else if(age<NagaBurrow.EMERGE) {
            source=burrowPlan.poses(age,count);
        } else {
            source=NagaBurrowMotions.recover(burrowPlan,age,count);
        }
        List<PartPose> next = new ArrayList<>(source);
        boolean tunnelTurn=age==NagaBurrow.LOCK && burrowPlan!=null
                && fullyBuried(previousPoses) && fullyBuried(source);
        boolean tunnelExit=age==NagaBurrow.EMERGE && fullyBuried(previousPoses) && fullyBuried(source);
        List<PartPose> solved=NagaPoseSolver.solve(next,tunnelTurn||tunnelExit?List.of():previousPoses);
        if(age>=NagaBurrow.LAUNCH && !NagaTerrain.sweepClear(naga,previousPoses,solved,burrowOrigin,burrowLanding,true)){
            if(age<=NagaBurrow.LAND)naga.move(MoverType.SELF,flightStepRoot.subtract(naga.position()));
            retreat("moving body section met terrain");
            return;
        }
        if(age>=NagaBurrow.LAUNCH&&age<=NagaBurrow.LAND)flightHistory.addLast(new FlightFrame(flightStepRoot,previousPoses));
        poses=solved;
        if(age==NagaBurrow.LAND) {
            facing=burrowPlan.yaw();
            naga.setYRot(facing);
            naga.yBodyRot=naga.yHeadRot=facing;
            // Commit the contact pose before applying the slam or playing its effects.
            naga.playSound(SoundEvents.RAVAGER_STEP,2.5F,.6F);
            groundBurst(burrowLanding,true);
        }
    }
    private boolean fullyBuried(List<PartPose> parts) {
        if(parts.isEmpty())return false;
        for(int i=0;i<parts.size();i++)
            if(NagaDimensions.box(parts.get(i),i,false).boundsMax().y>=Math.min(burrowOrigin.y,burrowLanding.y)-.1)return false;
        return true;
    }
    private void tryGrabFirst() {
        if(grabAttempted || grabbed!=null || !action.active(age) || poses.isEmpty())return;
        PartPose before=previousPoses.get(0),after=poses.get(0);
        var oldBox=NagaDimensions.box(before,0,true);
        var newBox=NagaDimensions.box(after,0,true);
        LivingEntity first=null;
        double firstTime=Double.POSITIVE_INFINITY;
        for(var victim:naga.level().getEntitiesOfClass(LivingEntity.class,bounds(oldBox).minmax(bounds(newBox)).inflate(1),this::attackable)){
            if(victim.isPassenger()||victim.isVehicle()||victim.getBbWidth()>3||victim.getBbHeight()>4)continue;
            AABB bb=victim.getBoundingBox();
            var target=OrientedBox.axisAligned(new Vector3d(bb.minX,bb.minY,bb.minZ),new Vector3d(bb.maxX,bb.maxY,bb.maxZ));
            // Inspect in increasing time order so only the first physical contact is captured.
            for(int step=0;step<=24;step++){
                double time=step/24.0;
                PartPose contact=before.lerp(after,time);
                if(NagaDimensions.box(contact,0,true).intersects(target)){
                    if(time<firstTime && naga.level().clip(new ClipContext(contact.center(),bb.getCenter(),
                            ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,naga)).getType()==HitResult.Type.MISS){
                        first=victim;firstTime=time;
                    }
                    break;
                }
            }
        }
        if(first==null)return;
        grabAttempted=true;
        DamageSource bite=new DamageSource(naga.damageSources().mobAttack(naga).typeHolder(),naga,naga,poses.get(0).center());
        boolean blocked=first.isDamageSourceBlocked(bite);
        boolean accepted=first.hurt(bite,2);
        if(blocked){stagger();return;}
        if(!accepted||!first.isAlive())return;
        Vec3 mouth=mouthPosition(first,0);
        AABB box=first.getBoundingBox().move(mouth.subtract(first.position()));
        if(naga.level().getBlockCollisions(first,box).iterator().hasNext())return;
        if(first.startRiding(naga,true)){
            grabbed=first;
            first.fallDistance=0;
            first.setDeltaMovement(Vec3.ZERO);
            naga.playSound(SoundEvents.GENERIC_EAT,1.5F,0.6F);
        }
    }
    private void updateGrab() {
        if(grabbed==null)return;
        if(!grabbed.isAlive()||grabbed.getVehicle()!=naga||grabbed.level()!=naga.level()||!action.burrow()){
            releaseGrab(false);return;
        }
        if(age>=NagaBurrow.LAND){releaseGrab(true);return;}
        Vec3 mouth=mouthPosition(grabbed,0);
        AABB moved=grabbed.getBoundingBox().move(mouth.subtract(grabbed.position()));
        if(naga.level().getBlockCollisions(grabbed,moved).iterator().hasNext()){
            if(age>=NagaBurrow.PEAK && mouth.y<=burrowLanding.y+2.5)releaseGrab(true);
            else {releaseGrab(false);abortBurrow("carried target met an obstacle");}
            return;
        }
        grabbed.setPos(mouth);
        grabbed.setDeltaMovement(Vec3.ZERO);
        grabbed.fallDistance=0;
    }
    public void passengerReleased(Entity passenger) {
        if(passenger==grabbed){grabbed=null;holding=false;passenger.fallDistance=0;}
    }
    private void releaseGrab(boolean slam) {
        LivingEntity victim=grabbed;
        if(victim==null)return;
        grabbed=null;holding=false;
        victim.stopRiding();
        victim.fallDistance=0;
        Vec3 release=victim.position();
        if(slam && victim.isAlive() && victim.level()==naga.level()){
            Vec3 base=burrowLanding;
            for(Vec3 offset:List.of(Vec3.ZERO,new Vec3(2,0,0),new Vec3(-2,0,0),new Vec3(0,0,2),new Vec3(0,0,-2))){
                Vec3 candidate=base.add(offset).add(0,0.05,0);
                if(!naga.level().getBlockCollisions(victim,victim.getBoundingBox().move(candidate.subtract(victim.position()))).iterator().hasNext()){
                    release=candidate;break;
                }
            }
            victim.teleportTo(release.x,release.y,release.z);
            victim.hurt(new DamageSource(naga.damageSources().mobAttack(naga).typeHolder(),naga,naga,release.add(0,2,0)),10);
            groundBurst(release,true);
            naga.playSound(SoundEvents.ANVIL_LAND,1.4F,0.65F);
        }
        victim.setDeltaMovement(Vec3.ZERO);
        victim.hurtMarked=true;
    }
    private void repelFromBody() {
        // Body movement remains a soft obstacle, never a hidden contact attack or stun.
        // Limit correction per victim so several neighboring parts cannot launch the player.
        Set<UUID> pushed = new HashSet<>();
        for (int i = 2; i < poses.size(); i++) {
            PartPose part = poses.get(i);
            OrientedBox box = NagaDimensions.box(part, i, true);
            for (LivingEntity victim : naga.level().getEntitiesOfClass(LivingEntity.class, bounds(box), this::attackable)) {
                AABB bb = victim.getBoundingBox();
                if (!box.intersects(OrientedBox.axisAligned(new Vector3d(bb.minX, bb.minY, bb.minZ),
                        new Vector3d(bb.maxX, bb.maxY, bb.maxZ))) || !pushed.add(victim.getUUID())) continue;
                Vec3 away = victim.position().subtract(part.center).multiply(1, 0, 1).normalize().scale(0.08);
                victim.push(away.x, 0, away.z);
                victim.hurtMarked = true;
            }
        }
    }
    public void receive(long serverTick, int sequence, NagaAction action, int age, int count, List<PartPose> parts, Vec3 origin, Vec3 target, Vec3 landing, boolean holding) {
        if (receivedPose && count < this.count && poses.size() == this.count + 1) {
            List<Double> floors = new ArrayList<>();
            for (int i = 0; i < poses.size(); i++) {
                Vec3 point = poses.get(i).center();
                var floor = naga.level().clip(new ClipContext(point, point.add(0, -40, 0),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, naga));
                floors.add(floor.getType() == HitResult.Type.MISS ? point.y - 6
                        : floor.getLocation().y + 0.72 * NagaDimensions.SCALE * NagaDimensions.width(i));
            }
            detached.add(new DetachedTail(count + 1, List.copyOf(poses), List.copyOf(floors), naga.level().getGameTime()));
        }
        this.action = action;
        this.age = age;
        this.count = count;
        this.sequence=sequence;
        this.holding=holding;
        this.burrowOrigin = origin;
        this.aim = target;
        this.burrowLanding = landing;
        previousPoses = poses.isEmpty() || poses.size() != parts.size() ? parts : poses;
        poses = List.copyOf(parts);
        poseTimeline.accept(new NagaPoseTimeline.Frame(serverTick,sequence,action,age,poses),naga.tickCount);
        receivedPose = true;
        applyBody();
    }
    public boolean hasPose() { return !poses.isEmpty() && (!naga.level().isClientSide || receivedPose); }
    private void applyBody() {
        if (poses.isEmpty()) return;
        // Keep the locomotion box at the entity root. Moving it to the animated head would
        // feed the animation offset back into Entity.move and make the whole snake drift.
        var parts = naga.getParts();
        if (parts == null) return;
        for (int i = 0; i < parts.length; i++) {
            NagaSegment part = (NagaSegment) parts[i];
            if (i < count && i + 1 < poses.size()) {
                PartPose pose = poses.get(i + 1);
                if (part.getBbWidth() == 0) part.activate();
                part.setPos(pose.center.x, pose.center.y - NagaDimensions.SCALE, pose.center.z);
                part.setRot(pose.yaw, pose.pitch);
                part.setBoundingBox(bounds(NagaDimensions.box(pose, i + 1, false)));
            } else {
                part.deactivate();
                part.setBoundingBox(new AABB(naga.position(), naga.position()));
            }
        }
    }
    public Optional<Vec3> ray(int part, Vec3 from, Vec3 to) {
        if (!hasPose() || part < 0 || part >= poses.size() || submerged(part)) return Optional.empty();
        var hit = NagaDimensions.box(poses.get(part), part, false).raycast(vector(from), vector(to));
        return hit.isPresent() ? Optional.of(from.lerp(to, hit.getAsDouble())) : Optional.empty();
    }
    private void hitTargets() {
        if (!action.active(age)) return;
        if (action == NagaAction.RESONATE) {
            Vec3 origin = poses.get(0).center;
            Vec3 forward = new Vec3(-Mth.sin(facing * Mth.DEG_TO_RAD), 0, Mth.cos(facing * Mth.DEG_TO_RAD));
            for (LivingEntity victim : naga.level().getEntitiesOfClass(LivingEntity.class,
                    new AABB(origin, origin).inflate(5 * NagaDimensions.SCALE, 2 * NagaDimensions.SCALE, 5 * NagaDimensions.SCALE), this::attackable)) {
                Vec3 delta = victim.getBoundingBox().getCenter().subtract(origin);
                if (delta.lengthSqr() <= 25 * NagaDimensions.SCALE * NagaDimensions.SCALE && delta.normalize().dot(forward) >= 0.65)
                    strike(victim, 5, true, origin);
            }
            if (naga.level() instanceof ServerLevel level)
                level.sendParticles(ParticleTypes.SONIC_BOOM, origin.x, origin.y, origin.z, 1, 0, 0, 0, 0);
            return;
        }
        if (action == NagaAction.ERUPT) {
            double radius = 2.1 * NagaDimensions.SCALE;
            AABB area = new AABB(aim.x - radius, aim.y, aim.z - radius, aim.x + radius, aim.y + 4.5 * NagaDimensions.SCALE, aim.z + radius);
            for (LivingEntity victim : naga.level().getEntitiesOfClass(LivingEntity.class, area, this::attackable)) {
                if (victim.position().subtract(aim).horizontalDistanceSqr() <= radius * radius) strike(victim, 8, false, aim);
            }
            return;
        }
        int first = action == NagaAction.TAIL ? Math.max(1, count - 2) : 0;
        int last = action == NagaAction.TAIL ? count : action.burrow() ? Math.min(2, count) : 0;
        for (int part = first; part <= last && action.active(age); part++) {
            OrientedBox before = NagaDimensions.box(previousPoses.get(part), part, true), after = NagaDimensions.box(poses.get(part), part, true);
            AABB broad = bounds(before).minmax(bounds(after)).inflate(1);
            for (LivingEntity victim : naga.level().getEntitiesOfClass(LivingEntity.class, broad, this::attackable)) {
                AABB box = victim.getBoundingBox();
                OrientedBox target = OrientedBox.axisAligned(new Vector3d(box.minX, box.minY, box.minZ), new Vector3d(box.maxX, box.maxY, box.maxZ));
                Vec3 delta = new Vec3(victim.getX() - victim.xo, victim.getY() - victim.yo, victim.getZ() - victim.zo);
                OrientedBox old = new OrientedBox(target.center().sub(vector(delta)), target.halfSize(), target.orientation());
                if (BoxSweep.trace(new BoxMotion(before, after), new BoxMotion(old, target), new BoxSweep.Budget(128, 10)).isConfirmedHit())
                    strike(victim, action.burrow() ? 8 : action == NagaAction.CHARGE ? 7 : 5, true, poses.get(part).center);
                if (action == NagaAction.STAGGER) return;
            }
        }
    }
    private boolean attackable(LivingEntity victim) {
        return victim != naga && !(victim instanceof Naga) && victim.isAlive() && !victim.isSpectator()
                && !(victim instanceof Player player && player.isCreative()) && naga.isOtherEntityWithinHomeArea(victim);
    }
    void strike(LivingEntity victim, float damage, boolean blockable, Vec3 origin) {
        HitResult obstruction = naga.level().clip(new ClipContext(origin, victim.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, naga));
        if (obstruction.getType() != HitResult.Type.MISS || !contacts.resolve("strike", victim.getUUID())) return;
        DamageSource source = blockable
                ? new DamageSource(naga.damageSources().mobAttack(naga).typeHolder(), naga, naga, origin)
                : new DamageSource(naga.level().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
                    .getHolderOrThrow(NagaEntities.ERUPTION), naga, naga, origin);
        boolean blocked = blockable && victim.isDamageSourceBlocked(source);
        boolean damaged = victim.hurt(source, damage);
        if (blocked) {
            if (action == NagaAction.CHARGE || action.burrow()) stagger();
            return;
        }
        if (damaged && (action == NagaAction.BITE || action == NagaAction.COIL))
            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 12, 1));
    }
    public static AABB bounds(OrientedBox box) {
        Vector3d min = box.boundsMin(), max = box.boundsMax();
        return new AABB(min.x, min.y, min.z, max.x, max.y, max.z);
    }
    private static Vector3d vector(Vec3 v) { return new Vector3d(v.x, v.y, v.z); }
    private static double smooth(double x) { return x * x * (3 - 2 * x); }
}
