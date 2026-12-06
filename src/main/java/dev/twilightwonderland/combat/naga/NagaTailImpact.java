package dev.twilightwonderland.combat.naga;

import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import twilightforest.entity.boss.Naga;

import java.util.ArrayList;
import java.util.UUID;

/** Only a real block collision can turn a tail launch into a wall stagger. */
public final class NagaTailImpact {
    private static final double STRENGTH = 3.4;
    private static final int WINDOW = 16;

    public record Launch(UUID owner, long until, Vec3 direction) {}
    public interface Tracked { void twilightWonderland$tailLaunch(Launch launch); }

    static Vec3 direction(Vec3 travel, Vec3 contact, Vec3 victim) {
        Vec3 outward = victim.subtract(contact).multiply(1, 0, 1).normalize();
        return travel.multiply(1, 0, 1).normalize().add(outward.scale(.35)).normalize();
    }

    static void launch(Naga naga, LivingEntity victim, Vec3 direction) {
        var tracked = (Tracked) victim;
        tracked.twilightWonderland$tailLaunch(null);
        if (direction.lengthSqr() < .9 || victim.isPassenger() || victim.noPhysics) return;
        Vec3 before = victim.getDeltaMovement();
        victim.knockback(STRENGTH, -direction.x, -direction.z);
        var after = victim.getDeltaMovement();
        if (after.equals(before)) return;
        victim.hurtMarked = true;
        Vec3 applied = after.subtract(before.scale(.5)).multiply(1, 0, 1);
        if (applied.lengthSqr() < .35 * .35) return;
        tracked.twilightWonderland$tailLaunch(new Launch(naga.getUUID(), victim.level().getGameTime() + WINDOW, applied.normalize()));
    }

    static boolean wallNearby(LivingEntity target) {
        if (target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) >= .9) return false;
        AABB box = target.getBoundingBox();
        double low = box.minY + Math.min(target.getStepHeight() + .06, box.getYsize() * .7);
        var area = new AABB(box.minX, low, box.minZ, box.maxX, box.maxY + .5, box.maxZ).inflate(10, 0, 10);
        return target.level().getBlockCollisions(target, area).iterator().hasNext();
    }

    static boolean wallOpportunity(LivingEntity target, AABB box, Vec3 direction) {
        double speed = STRENGTH * (1 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        if (speed < .35 || direction.lengthSqr() < .9) return false;
        Vec3 launch = direction.scale(Math.min(13, speed * 4));
        return wallLoss(target, box, launch, direction) > .4;
    }

    public static boolean collide(LivingEntity victim, Launch launch, Vec3 requested, Vec3 allowed) {
        if (!(victim.level() instanceof ServerLevel level) || level.getGameTime() >= launch.until()
                || !victim.isAlive() || victim.isPassenger() || victim.noPhysics) return true;
        var direction = launch.direction();
        var horizontal = requested.multiply(1, 0, 1);
        double forward = horizontal.dot(direction), loss = requested.subtract(allowed).dot(direction);
        if (forward < .32 || forward < horizontal.length() * .65) return false;
        // Player packets can already be shortened by local collision. In that case require
        // a forward move ending flush against a wall, not just proximity to one.
        boolean clipped = loss >= Math.max(.23, forward * .34);
        if (!clipped && (!(victim instanceof ServerPlayer) || forward < .45)) return false;
        var end = victim.getBoundingBox().move(allowed);
        double probe = clipped ? .22 : .05;
        if (wallLoss(victim, end, direction.scale(probe), direction) < probe * .55) return false;
        if (level.getEntity(launch.owner()) instanceof Naga naga && naga.isAlive()) {
            var combat = ((NagaAccess)naga).twilightWonderland$combat();
            if (!combat.dismembered() && combat.validTarget(victim) && !naga.isAlliedTo(victim)) {
                var at = end.getCenter();
                level.sendParticles(ParticleTypes.POOF, at.x, at.y, at.z, 14, .35, .3, .35, .09);
                victim.playSound(SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, 1, .8F);
                combat.unbalance(victim, 32);
            }
        }
        return true;
    }

    private static double wallLoss(LivingEntity victim, AABB box, Vec3 step, Vec3 forward) {
        double lower = Math.min(victim.getStepHeight() + .06, box.getYsize() * .7);
        AABB upper = new AABB(box.minX, box.minY + lower, box.minZ, box.maxX, box.maxY, box.maxZ);
        var shapes = new ArrayList<VoxelShape>();
        victim.level().getBlockCollisions(victim, upper.expandTowards(step).inflate(.002)).forEach(shapes::add);
        double x = step.x, z = step.z;
        if (Math.abs(x) < Math.abs(z)) {
            z = Shapes.collide(Direction.Axis.Z, upper, shapes, z);
            x = Shapes.collide(Direction.Axis.X, upper.move(0, 0, z), shapes, x);
        } else {
            x = Shapes.collide(Direction.Axis.X, upper, shapes, x);
            z = Shapes.collide(Direction.Axis.Z, upper.move(x, 0, 0), shapes, z);
        }
        return (step.x - x) * forward.x + (step.z - z) * forward.z;
    }

    private NagaTailImpact() {}
}
