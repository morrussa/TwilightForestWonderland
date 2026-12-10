package dev.twilightwonderland.client.item;

import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The mesh is in centered item space; palms and elbows are in first-person view space. */
final class RevolverViewRig {
    private static final float GRIP_X = (2.95F - 8.0F) / 16.0F;
    private static final float GRIP_Y = (6.85F - 8.0F) / 16.0F;
    final Matrix4f body, cylinder;
    final float side, fit;

    RevolverViewRig(RevolverReloadMotion.Frame frame, float side, float fit, float equip, float swing, float kick) {
        this.side = side;
        this.fit = fit;
        var key = frame.pose();
        float chop = Mth.sin(Mth.sqrt(swing) * Mth.PI);
        // Mirror the entire display, including the sockets, rather than asking the far arm to reach through the mesh.
        body = new Matrix4f().scaling(side, 1.0F, 1.0F).translate((0.23F + key.x() - 0.046F * chop) * fit,
                        -0.20F + key.y() - 0.48F * equip + 0.034F * kick,
                        -0.74F + key.z() + 0.051F * kick - 0.032F * chop)
                .rotateZ((key.roll() + 2.7F * kick - 8.0F * chop) * Mth.DEG_TO_RAD)
                .rotateY((12.0F + key.yaw() - 12.0F * chop) * Mth.DEG_TO_RAD)
                .rotateX((key.pitch() + 14.0F * kick - 7.0F * chop) * Mth.DEG_TO_RAD)
                .rotateY(Mth.HALF_PI).scale(0.90F).translate(-GRIP_X, -GRIP_Y, 0.0F);

        float open = frame.open();
        float angle = -Mth.HALF_PI * open;
        float dy = (2.22F * (Mth.cos(angle) - 1.0F) - 0.76F * Mth.sin(angle)) / 16.0F;
        float dz = (2.22F * Mth.sin(angle) + 0.76F * (Mth.cos(angle) - 1.0F)) / 16.0F;
        float center = RevolverReloadMotion.DRUM_Y;
        cylinder = new Matrix4f(body).translate(0.0F, dy + center, dz)
                .rotateX((key.drum() * open - 12.0F * Mth.sin(Mth.PI * open)) * Mth.DEG_TO_RAD)
                .translate(0.0F, -center, 0.0F);
    }

    Vector3f grip() {
        return body.transformPosition(GRIP_X, GRIP_Y, 0.068F, new Vector3f());
    }

    Vector3f support(RevolverReloadMotion.Gesture hand, boolean empty) {
        Vector3f idle = empty ? body.transformPosition(GRIP_X + 0.105F, GRIP_Y - 0.025F, -0.069F, new Vector3f())
                : new Vector3f(-0.38F * side * fit, -0.48F, -0.56F);
        Vector3f home = new Vector3f(-0.24F * side * fit, -0.255F, -0.62F);
        var point = hand.point();
        Vector3f socket = cylinder.transformPosition(point.x(), point.y(), point.z(), new Vector3f());
        float weight = hand.contact();
        float arc = 4.0F * weight * (1.0F - weight);
        return idle.lerp(home, hand.presence()).lerp(socket, weight)
                .add(-0.036F * side * arc, 0.065F * arc, 0.045F * arc);
    }
}
