package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.combat.collision.OrientedBox;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import org.joml.Vector3d;
import twilightforest.entity.boss.Naga;
import twilightforest.entity.boss.NagaSegment;
import java.util.*;

/**
 * Authoritative snake controller. Every committed frame owns its corresponding action age.
 * An obstruction closes damage immediately and recovers through previously accepted frames.
 */
public final class NagaCombat {
    public record PartPose(Vec3 center, float yaw, float pitch) {
        public PartPose lerp(PartPose other, double t) {
            return new PartPose(center.lerp(other.center, t),
                    yaw + Mth.wrapDegrees(other.yaw - yaw) * (float) t,
                    pitch + Mth.wrapDegrees(other.pitch - pitch) * (float) t);
        }
    }
    private record Accepted(Vec3 root, List<PartPose> poses, int age) {}
    private final Naga naga;
    private final NagaTailState tail = new NagaTailState();
    private final NagaTrail trail = new NagaTrail();
    private final Set<UUID> contacts = new HashSet<>();
    private final Set<String> scaleContacts = new HashSet<>();
    private final List<ResonantScale> scales = new ArrayList<>();
    private final Deque<Accepted> accepted = new ArrayDeque<>();
    private List<PartPose> poses = List.of(), previous = List.of(), stance = List.of();
    private NagaAction action = NagaAction.IDLE;
    private int age, sequence, cooldown = 35, pathCooldown, scatterCooldown, side = 1;
    private float facing, headDamage;
    private boolean bodyDamage, recovering;
    private Vec3 lastRoot, actionRoot = Vec3.ZERO, aim = Vec3.ZERO;
    private long lastServerTick = Long.MIN_VALUE;
    private int receivedAt, previousAge;
    private NagaAction previousAction = NagaAction.IDLE;
    private List<PartPose> severStart = List.of();
    private double settleFloor;

    public NagaCombat(Naga naga) { this.naga = naga; }
    public int count() { return tail.count(); }
    public NagaAction action() { return action; }
    public int age() { return age; }
    public int sequence() { return sequence; }
    public boolean busy() { return action != NagaAction.IDLE || recovering; }
    public boolean recovering() { return recovering; }
    public boolean hasPose() { return !poses.isEmpty(); }
    public boolean bodyDamage() { return bodyDamage; }
    public List<PartPose> poses() { return poses; }
    public Vec3 aim() { return aim; }
    public boolean validTarget(LivingEntity target) {
        return target != null && target.isAlive() && target.level() == naga.level()
                && !(target instanceof Naga) && !(target instanceof Player p && (p.isCreative() || p.isSpectator()))
                && naga.isOtherEntityWithinHomeArea(target);
    }
    public static List<PartPose> interpolate(List<PartPose> a, List<PartPose> b, double t) {
        if (a.size() != b.size()) return b;
        List<PartPose> result = new ArrayList<>();
        for (int i = 0; i < b.size(); i++) result.add(a.get(i).lerp(b.get(i), t));
        return List.copyOf(result);
    }
    public List<PartPose> renderPoses(float partial) {
        return interpolate(previous, poses, renderFraction(partial));
    }
    private double renderFraction(float partial) { return Mth.clamp(naga.tickCount - receivedAt + partial, 0, 1); }
    public double renderAge(float partial) {
        return previousAction == action ? Mth.lerp(renderFraction(partial), previousAge, age) : age;
    }
    public NagaAction renderAction(float partial) { return action; }

    /** Decisions request movement or a complete preflighted action; they never advance poses. */
    public void tickDecision() {
        if (naga.level().isClientSide || !naga.isAlive()) return;
        if (cooldown > 0) cooldown--;
        if (pathCooldown > 0) pathCooldown--;
        if (scatterCooldown > 0) scatterCooldown--;
        scales.removeIf(s -> !s.isAlive());
        LivingEntity target = naga.getTarget();
        if (!validTarget(target)) { cancel(); return; }
        if (busy()) { stopMovement(); return; }
        if (!hasPose()) return;
        double distance = naga.position().distanceTo(target.position());
        if (cooldown == 0 && naga.hasLineOfSight(target)) {
            float yaw = targetYaw(target.position());
            if (Math.abs(Mth.wrapDegrees(yaw - naga.getYRot())) < 65) {
                if (!scales.isEmpty() && distance < 25 && start(NagaAction.RESONATE)) return;
                if (distance < 4 && canReach(NagaAction.CLOSE_BITE, target, yaw) && start(NagaAction.CLOSE_BITE)) return;
                if (distance < 11 && canReach(NagaAction.BITE, target, yaw) && start(NagaAction.BITE)) return;
                if (count() >= 8 && nearTail(target) && start(NagaAction.TAIL)) return;
                if (distance >= 9 && distance < 22 && canReach(NagaAction.CHARGE, target, yaw)
                        && start(NagaAction.CHARGE)) return;
                if (count() >= 6 && distance > 8 && distance < 25 && scales.isEmpty() && scatterCooldown == 0
                        && start(NagaAction.SCATTER)) return;
            }
            cooldown = 12;
        }
        if (distance < 5 && naga.hasLineOfSight(target)) {
            stopMovement();
            return;
        }
        if (pathCooldown == 0) {
            naga.getNavigation().moveTo(target, .65);
            pathCooldown = 16;
        }
    }
    private float targetYaw(Vec3 target) {
        // Front joints turn around the planted shoulder, not around the elevated head.
        // A head-relative aim rotates the entire neck past a target after a curved approach.
        Vec3 pivot = poses.size() > NagaRig.shoulder(count()) ? poses.get(NagaRig.shoulder(count())).center() : naga.position();
        Vec3 direction = target.subtract(pivot);
        return (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
    }
    private boolean nearTail(LivingEntity target) {
        for (int i = Math.max(6, count() - 4); i < poses.size(); i++)
            if (poses.get(i).center().distanceToSqr(target.position()) < 36) return true;
        return false;
    }
    private boolean canReach(NagaAction candidate, LivingEntity target, float yaw) {
        for (int tick = candidate.activeStart; tick < candidate.activeEnd; tick += 2) {
            var predicted = NagaRig.action(poses, candidate, tick, yaw, side);
            if (NagaDimensions.box(predicted.get(0), 0, true).intersects(axisBox(target.getBoundingBox().inflate(.35)))) return true;
        }
        return false;
    }
    /** Also used by the isolated fixture. Unsafe or unsupported moves are rejected before windup. */
    public boolean start(NagaAction next) {
        if (naga.level().isClientSide || !hasPose()) return false;
        if (next == NagaAction.IDLE) { cancel(); return true; }
        if (busy()) return false;
        if ((next == NagaAction.TAIL && count() < 8) || (next == NagaAction.SCATTER && count() < 6)) return false;
        LivingEntity target = naga.getTarget();
        float yaw = validTarget(target) ? targetYaw(target.position()) : naga.getYRot();
        if (Math.abs(Mth.wrapDegrees(yaw - naga.getYRot())) > 65) return false;
        int chosenSide = sequence % 2 == 0 ? 1 : -1;
        if (!preflight(next, yaw, chosenSide)) {
            if (next != NagaAction.TAIL || !preflight(next, yaw, -chosenSide)) return false;
            chosenSide = -chosenSide;
        }
        action = next;
        if (next == NagaAction.SCATTER) scatterCooldown = 360;
        age = 0;
        sequence++;
        side = chosenSide;
        facing = yaw;
        headDamage = 0;
        actionRoot = naga.position();
        stance = poses;
        aim = validTarget(target) ? target.position() : naga.position().add(NagaRig.forward(yaw).scale(8));
        accepted.clear();
        accepted.addLast(new Accepted(actionRoot, stance, 0));
        contacts.clear();
        stopMovement();
        naga.setDazed(next == NagaAction.STAGGER);
        naga.playSound(twilightforest.init.TFSounds.NAGA_RATTLE.get(), 1.2F, .85F);
        return true;
    }
    private boolean preflight(NagaAction next, float yaw, int candidateSide) {
        List<PartPose> last = poses;
        for (int tick = 1; tick <= next.duration; tick++) {
            var planned = NagaRig.action(poses, next, tick, yaw, candidateSide);
            if (!NagaTerrain.step(naga, last, planned)) return false;
            last = planned;
        }
        return true;
    }
    public void cancel() {
        if (!busy()) { stopMovement(); return; }
        recovering = true;
        contacts.clear();
        stopMovement();
    }
    public void stagger() { cancel(); naga.setDazed(true); cooldown = 50; }
    public void onHeadDamage(float damage) {
        if (bodyDamage || damage <= 0 || !busy()) return;
        headDamage += damage;
        if (headDamage >= Math.max(8, naga.getMaxHealth() * .045F)) stagger();
    }
    public void stopMovement() {
        naga.getNavigation().stop();
        NagaMoveControl.stop(naga);
    }
    /** Called once after vanilla root movement. Only accepted frames can cause damage. */
    public void updateBody() {
        if (naga.level().isClientSide) { applyBody(); return; }
        if (!naga.isAlive()) { cleanUp(); return; }
        previous = poses;
        if (lastRoot == null || naga.position().distanceToSqr(lastRoot) > 64) {
            action = NagaAction.IDLE; recovering = false; accepted.clear();
            trail.reset(naga.position(), List.of(), naga.getYRot());
            poses = spawnPose();
            if (!poses.isEmpty()) trail.reset(naga.position(), poses, naga.getYRot());
            lastRoot = naga.position();
        }
        if (!hasPose()) {
            var initial = spawnPose();
            if (!initial.isEmpty()) { poses = initial; previous = initial; trail.reset(naga.position(), poses, naga.getYRot()); }
        } else if (!severStart.isEmpty()) {
            stopMovement();
            var next = NagaRig.settle(severStart, (age + 1) / 36.0, settleFloor);
            if (NagaTerrain.clear(naga, next, false)) { poses = next; age++; }
            if (age >= 36) {
                Vec3 head = poses.get(0).center();
                naga.setPos(head.x, settleFloor, head.z);
                severStart = List.of(); finish();
            }
        } else if (recovering) {
            stopMovement();
            if (accepted.size() > 1) accepted.removeLast();
            Accepted back = accepted.peekLast();
            if (back != null) {
                var target = back.poses.subList(0, Math.min(count() + 1, back.poses.size()));
                if (NagaTerrain.step(naga, poses, target)) {
                    naga.setPos(back.root); poses = List.copyOf(target); age = back.age;
                } else accepted.clear();
            }
            if (accepted.size() <= 1) finish();
        } else if (action != NagaAction.IDLE) {
            stopMovement();
            int nextAge = age + 1;
            var next = NagaRig.action(stance, action, nextAge, facing, side);
            Vec3 wantedRoot = actionRoot.add(NagaRig.forward(facing).scale(NagaRig.chargeDistance(action, nextAge)));
            Vec3 shift = wantedRoot.subtract(naga.position());
            if (shift.lengthSqr() > 1e-8 && !naga.level().noCollision(naga, naga.getBoundingBox().move(shift).deflate(.03))
                    || !NagaTerrain.step(naga, poses, next)) {
                cancel();
            } else {
                naga.setPos(wantedRoot);
                poses = next;
                age = nextAge;
                accepted.addLast(new Accepted(wantedRoot, poses, age));
                events();
                if (action.active(age)) hitTargets();
                if (age >= action.duration && !recovering) finish();
            }
        } else {
            Vec3 move = naga.position().subtract(lastRoot);
            if (move.horizontalDistanceSqr() > 1e-8 || Math.abs(move.y) > .05) {
                var next = NagaRig.ground(naga.position(), naga.getYRot(), count(), trail,
                        (x, z) -> NagaTerrain.floor(naga, x, z, naga.getY()));
                if (NagaTerrain.step(naga, poses, next)) { poses = next; trail.accept(naga.position()); }
                else { naga.setPos(lastRoot); NagaMoveControl.stop(naga); }
            }
        }
        lastRoot = naga.position();
        applyBody();
        if (hasPose()) NagaNetwork.sync(naga);
    }
    private List<PartPose> spawnPose() {
        for (int side : new int[]{1, -1, 0}) {
            var pose = NagaRig.spawn(naga.position(), naga.getYRot(), count(), side,
                    (x, z) -> NagaTerrain.floor(naga, x, z, naga.getY()));
            if (NagaTerrain.clear(naga, pose, true)) return pose;
        }
        return List.of();
    }
    private void finish() {
        action = NagaAction.IDLE; age = 0; recovering = false; sequence++;
        stance = List.of(); accepted.clear(); contacts.clear();
        cooldown = Math.max(cooldown, 28);
        naga.setDazed(false); naga.setCharging(false);
        trail.reset(naga.position(), poses, naga.getYRot());
    }
    private void events() {
        if (action == NagaAction.SCATTER && age == 28 && poses.size() > 6 && naga.level() instanceof ServerLevel level) {
            Vec3 tail = poses.get(poses.size() - 1).center();
            for (int i = -1; i <= 1; i++) {
                ResonantScale scale = NagaEntities.SCALE.get().create(level);
                scale.setOwner(naga); scale.setPos(tail);
                Vec3 landing = aim.add(i * 2.5, 0, 0);
                scale.launch(landing); level.addFreshEntity(scale); scales.add(scale);
            }
        }
        if (action == NagaAction.RESONATE && age == 28) {
            for (var scale : scales) scale.arm(18, sequence);
            naga.playSound(SoundEvents.WARDEN_SONIC_CHARGE, 1.5F, 1.5F);
        }
        if (age == action.activeStart) naga.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, .7F);
        if (action == NagaAction.CHARGE && age < 32 && age % 5 == 0 && naga.level() instanceof ServerLevel level)
            level.sendParticles(ParticleTypes.CLOUD, aim.x, aim.y + .15, aim.z, 6, .7, .05, .7, .01);
    }
    private void hitTargets() {
        if (previous.size() != poses.size() || recovering) return;
        int first = action == NagaAction.TAIL ? Math.max(7, count() - 4) : 0;
        int end = action == NagaAction.TAIL ? count() : 0;
        for (int part = first; part <= end; part++) {
            AABB area = bounds(NagaDimensions.box(previous.get(part), part, true))
                    .minmax(bounds(NagaDimensions.box(poses.get(part), part, true))).inflate(.25);
            for (LivingEntity victim : naga.level().getEntitiesOfClass(LivingEntity.class, area)) {
                if (!validTarget(victim) || contacts.contains(victim.getUUID())) continue;
                for (int sample = 0; sample <= 6; sample++) {
                    PartPose pose = previous.get(part).lerp(poses.get(part), sample / 6.0);
                    if (NagaDimensions.box(pose, part, true).intersects(axisBox(victim.getBoundingBox()))
                            && visible(pose.center(), victim)) {
                        contacts.add(victim.getUUID());
                        strike(victim, pose.center(), action.damage);
                        break;
                    }
                }
                if (recovering) return;
            }
        }
    }
    private boolean visible(Vec3 from, LivingEntity victim) {
        return naga.level().clip(new ClipContext(from, victim.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, naga)).getType() == HitResult.Type.MISS;
    }
    private void strike(LivingEntity victim, Vec3 source, float damage) {
        Vec3 direction = source.subtract(victim.position()).multiply(1, 0, 1).normalize();
        if (victim.isBlocking() && victim.getViewVector(1).multiply(1, 0, 1).normalize().dot(direction) > 0) {
            victim.playSound(SoundEvents.SHIELD_BLOCK, 1, 1);
            if (action == NagaAction.BITE || action == NagaAction.CLOSE_BITE || action == NagaAction.CHARGE) stagger();
            return;
        }
        victim.hurt(new DamageSource(naga.damageSources().mobAttack(naga).typeHolder(), naga, naga, source), damage);
    }
    public void scaleHit(LivingEntity victim, Vec3 source, int burst) {
        if (validTarget(victim) && visible(source, victim) && scaleContacts.add(burst + ":" + victim.getUUID()))
            strike(victim, source, 4);
    }
    public boolean hurtPart(DamageSource source, float amount, int index) {
        if (naga.level().isClientSide || index < 0 || index >= count()) return false;
        float before = naga.getHealth();
        bodyDamage = true;
        boolean hurt;
        try { hurt = naga.hurt(source, amount * .65F); } finally { bodyDamage = false; }
        if (hurt && tail.hurt(index, before - naga.getHealth(), naga.getMaxHealth())) {
            if (poses.size() > count() + 1) poses = List.copyOf(poses.subList(0, count() + 1));
            previous = poses; stagger(); applyBody();
            if (count() < 6 && poses.size() == count() + 1) {
                Vec3 end = poses.get(count()).center();
                double floor = NagaTerrain.floor(naga, end.x, end.z, naga.getY());
                if (Double.isFinite(floor)) {
                    severStart = poses; settleFloor = floor; age = 0; action = NagaAction.STAGGER;
                    recovering = false; accepted.clear(); sequence++;
                }
            }
        }
        return hurt;
    }
    public void saveTail(CompoundTag tag) {
        tag.putInt("WonderlandNagaSegments", count());
        ListTag damage = new ListTag();
        for (float value : tail.damageSnapshot()) damage.add(FloatTag.valueOf(value));
        tag.put("WonderlandNagaDamage", damage);
    }
    public void loadTail(CompoundTag tag) {
        if (!tag.contains("WonderlandNagaSegments") && tag.contains("TwilightWonderlandTail")) {
            CompoundTag legacy = tag.getCompound("TwilightWonderlandTail");
            tag.putInt("WonderlandNagaSegments", legacy.contains("Count") ? legacy.getInt("Count") : 12);
            tag.put("WonderlandNagaDamage", legacy.getList("Damage", 5).copy());
        }
        if (tag.contains("WonderlandNagaSegments")) {
            ListTag data = tag.getList("WonderlandNagaDamage", 5);
            float[] damage = new float[Math.min(12, data.size())];
            for (int i = 0; i < damage.length; i++) damage[i] = data.getFloat(i);
            tail.restore(tag.getInt("WonderlandNagaSegments"), damage);
        }
        action = NagaAction.IDLE; recovering = false; lastRoot = null;
    }
    public Optional<Vec3> ray(int part, Vec3 from, Vec3 to) {
        if (part < 0 || part >= poses.size()) return Optional.empty();
        var t = NagaDimensions.box(poses.get(part), part, false)
                .raycast(new Vector3d(from.x, from.y, from.z), new Vector3d(to.x, to.y, to.z));
        return t.isPresent() ? Optional.of(from.lerp(to, t.getAsDouble())) : Optional.empty();
    }
    public void receive(long tick, int sequence, NagaAction action, int age, int count, List<PartPose> poses, boolean recovering) {
        if (tick <= lastServerTick) return;
        lastServerTick = tick; previous = this.poses; previousAction = this.action; previousAge = this.age;
        this.sequence = sequence; this.action = action; this.age = age; this.poses = List.copyOf(poses);
        this.recovering = recovering; receivedAt = naga.tickCount;
        tail.restore(count, new float[12]);
        applyBody();
    }
    private void applyBody() {
        var parts = naga.getParts();
        if (parts == null) return;
        for (int i = 0; i < parts.length; i++) if (parts[i] instanceof NagaSegment part) {
            if (i >= count() || i + 1 >= poses.size()) {
                if (part.getBbWidth() > 0) part.deactivate();
                continue;
            }
            var pose = poses.get(i + 1);
            part.setPos(pose.center().x, pose.center().y - NagaDimensions.height(i + 1), pose.center().z);
            if (part.getBbWidth() == 0) part.activate();
            part.setBoundingBox(bounds(NagaDimensions.box(pose, i + 1, false)));
        }
    }
    public void cleanUp() {
        for (var scale : scales) scale.discard();
        scales.clear(); scaleContacts.clear(); contacts.clear(); accepted.clear();
    }
    public static AABB bounds(OrientedBox box) {
        Vector3d min = box.boundsMin(), max = box.boundsMax();
        return new AABB(min.x, min.y, min.z, max.x, max.y, max.z);
    }
    private static OrientedBox axisBox(AABB box) {
        return OrientedBox.axisAligned(new Vector3d(box.minX, box.minY, box.minZ), new Vector3d(box.maxX, box.maxY, box.maxZ));
    }
}
