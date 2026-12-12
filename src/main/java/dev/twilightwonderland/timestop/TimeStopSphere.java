package dev.twilightwonderland.timestop;

import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Pure geometric & timing model for an active spherical Time Stop domain.
 */
public final class TimeStopSphere {
    private final UUID ownerId;
    private final ResourceKey<Level> dimension;
    private final Vec3 center;
    private final double radius;
    private final double radiusSqr;
    private final int maxTicks;
    private int remainingTicks;

    public TimeStopSphere(UUID ownerId, ResourceKey<Level> dimension, Vec3 center, double radius, int durationTicks) {
        this.ownerId = ownerId;
        this.dimension = dimension;
        this.center = center;
        this.radius = Math.max(1.0, radius);
        this.radiusSqr = this.radius * this.radius;
        this.maxTicks = Math.max(1, durationTicks);
        this.remainingTicks = this.maxTicks;
    }

    public UUID ownerId() {
        return ownerId;
    }

    public ResourceKey<Level> dimension() {
        return dimension;
    }

    public Vec3 center() {
        return center;
    }

    public double radius() {
        return radius;
    }

    public int maxTicks() {
        return maxTicks;
    }

    public int remainingTicks() {
        return remainingTicks;
    }

    public int elapsedTicks() {
        return Math.max(0, maxTicks - remainingTicks);
    }

    public boolean contains(Vec3 point) {
        return point.distanceToSqr(center) <= radiusSqr;
    }

    public boolean contains(double x, double y, double z) {
        double dx = x - center.x;
        double dy = y - center.y;
        double dz = z - center.z;
        return dx * dx + dy * dy + dz * dz <= radiusSqr;
    }

    /** True if any point of the given bounding box lies within this sphere. */
    public boolean intersects(AABB box) {
        if (box == null) return false;
        double cx = Mth.clamp(center.x, box.minX, box.maxX);
        double cy = Mth.clamp(center.y, box.minY, box.maxY);
        double cz = Mth.clamp(center.z, box.minZ, box.maxZ);
        return contains(cx, cy, cz);
    }

    /** Advances by 1 tick; returns true when the sphere has expired. */
    public boolean tick() {
        if (remainingTicks > 0) {
            remainingTicks--;
        }
        return remainingTicks <= 0;
    }

    /** Smooth visual expansion scale (0 -> 1 over first 7 ticks). */
    public static float expansionScale(float elapsedTicks) {
        if (elapsedTicks <= 0.0F) return 0.05F;
        if (elapsedTicks >= 7.0F) return 1.0F;
        float t = elapsedTicks / 7.0F;
        float inv = 1.0F - t;
        return 0.05F + 0.95F * (1.0F - inv * inv * inv);
    }
}
