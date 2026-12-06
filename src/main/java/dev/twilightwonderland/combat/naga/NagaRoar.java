package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** An expanding horizontal shock ring with a bounded vertical reach. */
public final class NagaRoar {
    public static final double RANGE = 32, HEIGHT = 7;
    public static final int WAVE_TICKS = 16, FLINCH_TICKS = 28, WEAKNESS_TICKS = 42;

    public static AABB bounds(Vec3 origin, double radius) {
        return new AABB(origin, origin).inflate(radius, HEIGHT, radius);
    }

    public static double radius(double age) {
        return RANGE * Math.max(0, Math.min(1, (age - NagaAction.ROAR.eventTick()) / WAVE_TICKS));
    }
    public static Vec3 mouth(NagaCombat.PartPose head) {
        double pitch = Math.toRadians(head.pitch());
        return head.center().add(NagaRig.forward(head.yaw()).scale(1.8 * Math.cos(pitch)))
                .add(0, -1.8 * Math.sin(pitch), 0);
    }
    public static boolean crosses(Vec3 origin, AABB box, double previousRadius, double radius) {
        double nearX = Math.max(box.minX - origin.x, Math.max(0, origin.x - box.maxX));
        double nearY = Math.max(box.minY - origin.y, Math.max(0, origin.y - box.maxY));
        double nearZ = Math.max(box.minZ - origin.z, Math.max(0, origin.z - box.maxZ));
        double farX = Math.max(Math.abs(box.minX - origin.x), Math.abs(box.maxX - origin.x));
        double farZ = Math.max(Math.abs(box.minZ - origin.z), Math.abs(box.maxZ - origin.z));
        return nearY <= HEIGHT && nearX * nearX + nearZ * nearZ <= radius * radius
                && farX * farX + farZ * farZ >= previousRadius * previousRadius;
    }
    private NagaRoar() {}
}
