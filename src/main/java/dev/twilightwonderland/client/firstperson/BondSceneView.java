package dev.twilightwonderland.client.firstperson;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Actor-local coordinates in blocks: +X viewer right, +Y up, +Z toward the viewer. */
public record BondSceneView(float blend, Vec3 eye, Vec3 focus, float roll, float fov) {
    public static Vec3 world(Vec3 anchor, float yaw, Vec3 local) {
        Vec3 front = Vec3.directionFromRotation(0, yaw);
        return anchor.add(front.z * local.x + front.x * local.z, local.y,
                -front.x * local.x + front.z * local.z);
    }

    public Vec3 position(Vec3 playerEye, Vec3 anchor, float yaw) {
        return playerEye.lerp(world(anchor, yaw, eye), blend);
    }

    public record Angles(float yaw, float pitch) {}

    public Angles angles(Vec3 camera, Vec3 anchor, float yaw, float startYaw, float startPitch) {
        Vec3 dir = world(anchor, yaw, focus).subtract(camera);
        float aim = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(dir.y, Math.max(0.001, dir.horizontalDistance())));
        // Keep the branch of the turn stable even when a close approach crosses +/-180.
        float base = startYaw + Mth.wrapDegrees(yaw + 180 - startYaw);
        return new Angles(Mth.lerp(blend, startYaw, base + Mth.wrapDegrees(aim - base)),
                Mth.lerp(blend, startPitch, Mth.clamp(pitch, -80, 80)));
    }
}
