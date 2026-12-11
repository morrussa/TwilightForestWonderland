package dev.twilightwonderland.client.item;

import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The mesh is in centered item space; palms and elbows are in first-person view space.
 *
 * <p>Rest places the grip low and to the side so the muzzle converges towards, but never reaches,
 * the crosshair. Draw, recoil, locomotion weight, melee and sway are layered on the keyed reload
 * pose in view space, which keeps every motion in one place and lets the unit tests project the result.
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

    final Matrix4f body, carrier, cylinder;
    final float side, fit;
    private final float brace;
    private final float inward;
    private final float supportJolt;

    RevolverViewRig(RevolverReloadMotion.Frame frame, float side, float fit, RevolverDraw.Offset draw,
                    RevolverRecoil.State recoil, RevolverDrum drum, float chop, float time, float inward) {
        this(frame, side, fit, draw, recoil, drum,
                new RevolverLocomotion.Melee(-0.046F * chop, 0.0F, -0.032F * chop, -7.0F * chop, -12.0F * chop, -8.0F * chop, 0.0F),
                RevolverLocomotion.Pose.REST, time, inward);
    }

    RevolverViewRig(RevolverReloadMotion.Frame frame, float side, float fit, RevolverDraw.Offset draw,
                    RevolverRecoil.State recoil, RevolverDrum drum, RevolverLocomotion.Melee melee,
                    RevolverLocomotion.Pose loco, float time, float inward) {
        this.side = side;
        this.fit = fit;
        this.brace = draw.brace();
        this.inward = inward;
        this.supportJolt = Mth.clamp(recoil.back() / 0.16F, 0.0F, 1.25F);
        var key = frame.pose();
        float breathScale = loco.breathScale();
        float breathe = Mth.sin(time * BREATHE_RATE) * breathScale;
        float drift = Mth.sin(time * DRIFT_RATE + 1.3F) * breathScale;
        // Two-beat inward turn: sweeps wide and low before drawing the heavy bore straight between the player's eyes.
        float sweep = Mth.sin(Mth.PI * inward);
        float tremor = Mth.clamp((inward - 0.65F) / 0.35F, 0.0F, 1.0F);
        float shakeX = tremor * (0.0020F * Mth.sin(time * 2.7F) + 0.0012F * Mth.sin(time * 4.3F));
        float shakeY = tremor * (0.0018F * Mth.cos(time * 3.1F) + 0.0010F * Mth.sin(time * 5.1F));
        float shakeRoll = tremor * 0.55F * Mth.sin(time * 2.9F);
        // Mirror the entire display, including the sockets, rather than asking the far arm to reach through the mesh.
        body = new Matrix4f().scaling(side, 1.0F, 1.0F)
                .translate((REST_X + key.x() + draw.x() + recoil.side() + loco.x() + melee.x()
                                + 0.004F * drift - 0.16F * inward + 0.085F * sweep + shakeX) * fit,
                        REST_Y + key.y() + draw.y() + recoil.rise() + loco.y() + melee.y()
                                + 0.006F * breathe + 0.095F * inward - 0.045F * sweep + shakeY,
                        REST_Z + key.z() + draw.z() + recoil.back() * (1.0F - 2.3F * inward) + loco.z() + melee.z()
                                - 0.38F * inward - 0.14F * sweep)
                .rotateZ((REST_ROLL + key.roll() + draw.roll() + recoil.roll() * (1.0F - 2.4F * inward)
                        + loco.roll() + melee.roll() + 0.40F * drift - 14.0F * inward + 12.0F * sweep + shakeRoll) * Mth.DEG_TO_RAD)
                .rotateY((REST_YAW + key.yaw() + draw.yaw() + recoil.yaw() - 0.55F * recoil.pitch() * inward
                        + loco.yaw() + melee.yaw() + 158.0F * inward) * Mth.DEG_TO_RAD)
                .rotateX((REST_PITCH + key.pitch() + draw.pitch() + recoil.pitch() * (1.0F - 0.55F * inward)
                        + loco.pitch() + melee.pitch() + 0.45F * breathe + 17.0F * inward - 8.0F * sweep) * Mth.DEG_TO_RAD)
                .rotateY(Mth.HALF_PI).scale(0.90F).translate(-SOCKET_X, -SOCKET_Y, 0.0F);

        float open = frame.open();
        float angle = -Mth.HALF_PI * open;
        float dy = (2.22F * (Mth.cos(angle) - 1.0F) - 0.76F * Mth.sin(angle)) / 16.0F;
        float dz = (2.22F * Mth.sin(angle) + 0.76F * (Mth.cos(angle) - 1.0F)) / 16.0F;
        float center = RevolverReloadMotion.DRUM_Y;
        carrier = new Matrix4f(body).translate(0.0F, dy + center, dz)
                .rotateX((key.drum() * open - 12.0F * Mth.sin(Mth.PI * open)) * Mth.DEG_TO_RAD)
                .translate(0.0F, -center, 0.0F);
        cylinder = new Matrix4f(carrier).translate(0.0F, center, 0.0F)
                .rotateX(drum.degrees() * Mth.DEG_TO_RAD).translate(0.0F, -center, 0.0F);
    }

    Vector3f grip() {
        return body.transformPosition(SOCKET_X, SOCKET_Y, 0.068F, new Vector3f());
    }

    Vector3f support(RevolverReloadMotion.Gesture hand, boolean empty) {
        Vector3f idle = empty ? body.transformPosition(SOCKET_X + 0.105F, SOCKET_Y - 0.025F, -0.069F, new Vector3f())
                : new Vector3f(-0.23F * side * fit, -0.68F, -0.68F);
        // Drop the support hand clear during the draw spin and when turning the barrel inward toward the camera.
        float hold = brace * (1.0F - Mth.clamp(inward * 1.6F, 0.0F, 1.0F));
        if (empty && hold < 1.0F) idle = new Vector3f(-0.30F * side * fit, -0.85F, -0.58F).lerp(idle, hold);
        // Support palm briefly jolts outward/downward as it absorbs the heavy-caliber blast before clamping back.
        if (empty && supportJolt > 0.01F && hand.presence() < 0.01F) {
            idle = new Vector3f(idle).add(-0.024F * side * fit * supportJolt, -0.028F * supportJolt, 0.018F * supportJolt);
        }
        Vector3f home = new Vector3f(-0.09F * side * fit, -0.455F, -0.74F);
        var point = hand.point();
        Vector3f socket = carrier.transformPosition(point.x(), point.y(), point.z(), new Vector3f());
        float weight = hand.contact();
        float arc = 4.0F * weight * (1.0F - weight);
        return idle.lerp(home, hand.presence()).lerp(socket, weight)
                .add(-0.036F * side * arc, 0.065F * arc, 0.045F * arc);
    }
}
