package dev.twilightwonderland.client.item;

import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The mesh is in centered item space; palms and elbows are in first-person view space.
 *
 * <p>Rest places the grip low and to the side so the muzzle converges towards, but never reaches,
 * the crosshair. Draw, recoil and sway are layered on the keyed reload pose in view space, which
 * keeps every motion in one place and lets the unit tests project the result.
 */
final class RevolverViewRig {
    private static final float SOCKET_X = (2.95F - 8.0F) / 16.0F;
    private static final float SOCKET_Y = (6.85F - 8.0F) / 16.0F;
    /** Rest grip socket in view space, and the rest orientation of the frame. */
    static final float REST_X = 0.38F;
    static final float REST_Y = -0.40F;
    static final float REST_Z = -0.86F;
    static final float REST_YAW = 2.0F;
    static final float REST_PITCH = -3.0F;
    static final float REST_ROLL = 4.0F;
    /** Elbow reference points; they set the arm direction the reload passes were tuned against. */
    static final float ELBOW_X = 0.75F;
    static final float ELBOW_Y = -0.75F;
    static final float ELBOW_Z = -0.18F;
    static final float SUPPORT_ELBOW_X = 0.39F;
    static final float SUPPORT_ELBOW_Y = -0.75F;
    static final float SUPPORT_ELBOW_Z = -0.18F;
    private static final float BREATHE_RATE = Mth.TWO_PI / 64.0F;
    private static final float DRIFT_RATE = Mth.TWO_PI / 128.0F;

    final Matrix4f body, cylinder;
    final float side, fit;
    private final float brace;

    RevolverViewRig(RevolverReloadMotion.Frame frame, float side, float fit, RevolverDraw.Offset draw,
                    RevolverRecoil.State recoil, float chop, float time) {
        this.side = side;
        this.fit = fit;
        this.brace = draw.brace();
        var key = frame.pose();
        float breathe = Mth.sin(time * BREATHE_RATE);
        float drift = Mth.sin(time * DRIFT_RATE + 1.3F);
        // Mirror the entire display, including the sockets, rather than asking the far arm to reach through the mesh.
        body = new Matrix4f().scaling(side, 1.0F, 1.0F)
                .translate((REST_X + key.x() + draw.x() + recoil.side() + 0.004F * drift - 0.046F * chop) * fit,
                        REST_Y + key.y() + draw.y() + recoil.rise() + 0.006F * breathe,
                        REST_Z + key.z() + draw.z() + recoil.back() - 0.032F * chop)
                .rotateZ((REST_ROLL + key.roll() + draw.roll() + recoil.roll() + 0.40F * drift - 8.0F * chop) * Mth.DEG_TO_RAD)
                .rotateY((REST_YAW + key.yaw() + draw.yaw() + recoil.yaw() - 12.0F * chop) * Mth.DEG_TO_RAD)
                .rotateX((REST_PITCH + key.pitch() + draw.pitch() + recoil.pitch() + 0.45F * breathe - 7.0F * chop) * Mth.DEG_TO_RAD)
                .rotateY(Mth.HALF_PI).scale(0.90F).translate(-SOCKET_X, -SOCKET_Y, 0.0F);

        float open = frame.open();
        float angle = -Mth.HALF_PI * open;
        float dy = (2.22F * (Mth.cos(angle) - 1.0F) - 0.76F * Mth.sin(angle)) / 16.0F;
        float dz = (2.22F * Mth.sin(angle) + 0.76F * (Mth.cos(angle) - 1.0F)) / 16.0F;
        float center = RevolverReloadMotion.DRUM_Y;
        cylinder = new Matrix4f(body).translate(0.0F, dy + center, dz)
                .rotateX((key.drum() * open - 12.0F * Mth.sin(Mth.PI * open) + recoil.drum()) * Mth.DEG_TO_RAD)
                .translate(0.0F, -center, 0.0F);
    }

    Vector3f grip() {
        return body.transformPosition(SOCKET_X, SOCKET_Y, 0.068F, new Vector3f());
    }

    Vector3f support(RevolverReloadMotion.Gesture hand, boolean empty) {
        Vector3f idle = empty ? body.transformPosition(SOCKET_X + 0.105F, SOCKET_Y - 0.025F, -0.069F, new Vector3f())
                : new Vector3f(-0.23F * side * fit, -0.68F, -0.68F);
        if (empty && brace < 1.0F) idle = new Vector3f(-0.30F * side * fit, -0.85F, -0.58F).lerp(idle, brace);
        Vector3f home = new Vector3f(-0.09F * side * fit, -0.455F, -0.74F);
        var point = hand.point();
        Vector3f socket = cylinder.transformPosition(point.x(), point.y(), point.z(), new Vector3f());
        float weight = hand.contact();
        float arc = 4.0F * weight * (1.0F - weight);
        return idle.lerp(home, hand.presence()).lerp(socket, weight)
                .add(-0.036F * side * arc, 0.065F * arc, 0.045F * arc);
    }
}
