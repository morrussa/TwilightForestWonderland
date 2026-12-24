package dev.twilightwonderland.client.hatter;

import dev.twilightwonderland.client.firstperson.BondSceneView;
import net.minecraft.world.phys.Vec3;

import static dev.twilightwonderland.client.companion.RabbitHugTimeline.bell;
import static dev.twilightwonderland.client.companion.RabbitHugTimeline.smoothstep;

/** Offer, transfer, turn the chipped edge around, sip, return. Times match embrace_tea. */
public final class MadHatterTeaTimeline {
    public static final int DURATION_TICKS = 116;
    public static final float DURATION_SEC = DURATION_TICKS / 20F;
    public static final float RIM = 0.078125F;
    public static final float HEIGHT = 0.109375F;
    public static final double MAX_SEAT_ADJUSTMENT = 0.008;

    public record Pose(BondSceneView view, float hand, float transfer, float turn, float lift, float tilt,
                       float teaLevel, float chill, float caption) {
        /** The glove carries the base throughout the lift. Only seat the lip at the very end:
         * a blend to the mouth during the lift makes the cup leave her hand mid-arc. */
        public Vec3 cup(Vec3 palm, Vec3 mouth) {
            Vec3 offered = new Vec3(0.21, 0.68, 0.72).lerp(new Vec3(-0.022, 1.085, 0.514), hand);
            if (lift <= 0) return offered.lerp(palm, transfer);
            double rad = Math.toRadians(tilt);
            Vec3 sip = mouth.add(0, -HEIGHT * Math.cos(rad) - RIM * Math.sin(rad),
                    RIM * Math.cos(rad) - HEIGHT * Math.sin(rad));
            Vec3 correction = sip.subtract(palm);
            double distance = correction.length();
            return palm.add(correction.scale(smoothstep(0.90F, 1, lift) * MAX_SEAT_ADJUSTMENT
                    / Math.max(MAX_SEAT_ADJUSTMENT, distance)));
        }

        public Vec3 playerWrist(Vec3 base) {
            Vec3 touch = base.add(0.052, -0.034, 0.031);
            return touch.lerp(new Vec3(0.37, 0.65, 0.84), transfer * (1 - hand));
        }
    }

    public static Pose sample(float t, boolean lowSen) {
        float frame = smoothstep(0, 0.95F, t) * (1 - smoothstep(4.88F, DURATION_SEC, t));
        float hand = smoothstep(0.42F, 1.02F, t) * (1 - smoothstep(1.14F, 1.66F, t))
                + smoothstep(4.06F, 4.55F, t) * (1 - smoothstep(4.78F, 5.32F, t));
        float transfer = smoothstep(0.88F, 1.12F, t) * (1 - smoothstep(4.5F, 4.78F, t));
        float turn = smoothstep(1.35F, 2.42F, t);
        float lift = smoothstep(2.48F, 3.12F, t) * (1 - smoothstep(3.77F, 4.42F, t));
        float sip = smoothstep(3.12F, 3.43F, t) * (1 - smoothstep(3.58F, 3.77F, t));
        float chill = lowSen ? Math.max(0.76F * bell(t, 2.32F, 0.68F),
                smoothstep(2.90F, 3.54F, t) * (1 - smoothstep(4.10F, 4.77F, t))) : 0;
        float watchCup = smoothstep(0.44F, 1.28F, t) * (1 - smoothstep(2.35F, 3.18F, t));
        float close = smoothstep(1.16F, 2.95F, t) * (1 - smoothstep(3.86F, 4.65F, t));
        var eye = new Vec3(0.065 - 0.205 * close, 1.505 + 0.036 * lift, 1.19 - 0.21 * close);
        var focus = new Vec3(-0.078 * watchCup, 1.314 - 0.085 * watchCup + 0.053 * lift, 0.28 + 0.12 * watchCup);
        var view = new BondSceneView(frame, eye, focus, frame * (1.4F * watchCup - 1.6F * lift + chill), 53 - 4 * close);
        return new Pose(view, hand, transfer, -180 * turn, lift, -10 * sip,
                0.075F - 0.018F * smoothstep(3.3F, 3.7F, t), chill,
                smoothstep(3.72F, 4.02F, t) * (1 - smoothstep(5.22F, 5.63F, t)));
    }

    private MadHatterTeaTimeline() {}
}
