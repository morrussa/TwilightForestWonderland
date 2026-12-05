package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Shared visual/physical wave geometry. No damage or movement-control override. */
public final class NagaRoar {
    public static final double RANGE = 24;
    public static final int WAVE_TICKS = 12;
    public static final int FLINCH_TICKS = 24;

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
        double farY = Math.max(Math.abs(box.minY - origin.y), Math.abs(box.maxY - origin.y));
        double farZ = Math.max(Math.abs(box.minZ - origin.z), Math.abs(box.maxZ - origin.z));
        return nearX * nearX + nearY * nearY + nearZ * nearZ <= radius * radius
                && farX * farX + farY * farY + farZ * farZ >= previousRadius * previousRadius;
    }
    private NagaRoar() {}
}
