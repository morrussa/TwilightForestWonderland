package dev.twilightwonderland.grapple;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.naga.NagaRaycast;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.entity.PartEntity;

import javax.annotation.Nullable;
import java.util.Arrays;

/** A short-lived server attachment. Never ride, teleport, damage, retarget or apply force to the target. */
public final class BossPin {
    public static final int WINDOW = 80;
    static final int REEL_LIMIT = 24;
    private static final TagKey<EntityType<?>> INCLUDE = tag("grapple_targets");
    private static final TagKey<EntityType<?>> EXCLUDE = tag("grapple_immune");
    private final LivingEntity owner;
    private final Entity part;
    private final Vec3 hitFraction;
    private Vec3 bearing;
    private Vec3 previousRoot;

    private static TagKey<EntityType<?>> tag(String name) {
        return TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, name));
    }

    private static Entity root(Entity entity) {
        return entity instanceof PartEntity<?> piece ? piece.getParent() : entity;
    }

    public static boolean eligible(Player player, Entity entity) {
        if (!(root(entity) instanceof LivingEntity mob) || mob instanceof Player || mob instanceof net.minecraft.world.entity.npc.Npc
                || mob instanceof dev.twilightwonderland.hatter.MadHatterEntity || mob instanceof TamableAnimal animal && animal.isTame()
                || mob.isAlliedTo(player) || mob.isSpectator() || mob.isInvisibleTo(player) || !mob.isAlive() || mob.isRemoved()
                || !entity.isPickable() || entity.isRemoved() || entity.isInvisibleTo(player)) return false;
        var type = mob.getType();
        return !type.is(EXCLUDE) && (type.is(INCLUDE) || type.is(Tags.EntityTypes.BOSSES));
    }

    /** Intersect the first pickable entity, not the first *eligible* entity behind a bystander. */
    @Nullable public static EntityHitResult pick(Player player, double range) {
        var eye = player.getEyePosition();
        var ray = player.getLookAngle().scale(range);
        var end = clip(player, eye.add(ray)).getLocation();
        return NagaRaycast.cast(player.level(), player, eye, end, player.getBoundingBox().expandTowards(ray).inflate(1),
                e -> e.isPickable() && !e.isSpectator() && !e.isInvisibleTo(player), eye.distanceToSqr(end), 0, true);
    }

    private static HitResult clip(Player player, Vec3 target) {
        return player.level().clip(new ClipContext(player.getEyePosition(), target,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
    }

    BossPin(EntityHitResult hit) {
        part = hit.getEntity();
        owner = (LivingEntity) root(part);
        previousRoot = owner.position();
        var box = part.getBoundingBox();
        var p = hit.getLocation().subtract(box.getCenter());
        hitFraction = new Vec3(fraction(p.x, box.getXsize()), fraction(p.y, box.getYsize()), fraction(p.z, box.getZsize()));
    }

    private static double fraction(double offset, double size) {
        return Mth.clamp(offset / Math.max(.01, size), -.5, .5);
    }

    Vec3 point() {
        var b = part.getBoundingBox();
        return b.getCenter().add(hitFraction.multiply(b.getXsize(), b.getYsize(), b.getZsize()));
    }

    boolean valid(ServerPlayer player, Vec3 previousPoint, double range) {
        if (owner.level() != player.level() || part.level() != player.level()
                || player.serverLevel().getEntity(owner.getUUID()) != owner || !eligible(player, part)
                || owner.position().distanceToSqr(previousRoot) > 36) return false;
        if (part != owner && (owner.getParts() == null || !Arrays.asList(owner.getParts()).contains(part))) return false;
        previousRoot = owner.position();
        var end = point();
        return end.distanceToSqr(previousPoint) <= 36 && player.getEyePosition().distanceToSqr(end) <= range * range
                && clip(player, end).getType() == HitResult.Type.MISS;
    }

    static Vec3 direction(Vec3 away, float side) {
        Vec3 flat = new Vec3(away.x, 0, away.z).normalize();
        if (flat.lengthSqr() < .5) return Vec3.ZERO;
        // Positive strafe is left; choose the side once, not a new orbit at each tick.
        double flank = side > .3 ? 1 : side < -.3 ? -1 : 0;
        return flat.scale(flank == 0 ? 1 : .74).add(-flat.z * flank * .67, 0, flat.x * flank * .67).normalize();
    }

    void aim(ServerPlayer player, float side) {
        bearing = direction(player.position().subtract(part.getBoundingBox().getCenter()), side);
    }

    /** Stand two blocks off the surface, not two blocks from the centre of a multi-block boss. */
    static Vec3 destination(AABB target, Vec3 direction, double radius, double feetY) {
        var center = target.getCenter();
        double scale = Math.max(Math.abs(direction.x), Math.abs(direction.z));
        if (scale < .01) return center;
        double x = direction.x / scale * (target.getXsize() / 2 + radius);
        double z = direction.z / scale * (target.getZsize() / 2 + radius);
        double y = Mth.clamp(feetY, target.minY, Math.max(target.minY, target.maxY - 1.4));
        return new Vec3(center.x + x, y, center.z + z).add(direction.scale(2));
    }

    @Nullable Vec3 step(ServerPlayer player) {
        if (bearing == null || bearing == Vec3.ZERO) return null;
        var bounds = player.getBoundingBox();
        var box = part.getBoundingBox();
        var target = destination(box, bearing, bounds.getXsize() / 2, player.getY());
        Vec3 diff = target.subtract(player.position());
        if (diff.lengthSqr() < .36) return Vec3.ZERO;
        // Slow before contact. Stop rather than steering through a wall or through a second hitbox.
        Vec3 stride = diff.normalize().scale(Math.min(1.16, diff.length() * .68));
        var sweep = bounds.expandTowards(stride).deflate(.001);
        if (!player.level().noCollision(player, sweep) || sweep.intersects(box)
                || owner.isPickable() && sweep.intersects(owner.getBoundingBox())) return null;
        if (owner.getParts() != null) for (var p : owner.getParts()) {
            if (p != null && p.isPickable() && !p.isRemoved() && sweep.intersects(p.getBoundingBox())) return null;
        }
        return stride;
    }
}
