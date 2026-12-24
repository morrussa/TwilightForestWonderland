package dev.twilightwonderland.client.lake;

import dev.twilightwonderland.client.firstperson.BondSceneView;
import net.minecraft.world.phys.Vec3;

import static dev.twilightwonderland.client.lake.PastRabbitStrangleTimeline.bell;
import static dev.twilightwonderland.client.lake.PastRabbitStrangleTimeline.smoothstep;

/** A seated invitation to feel two beats of the tide. No vessel arms, throat grip or eye cover. */
public final class PastRabbitEmbraceTimeline {
    public static final int DURATION_TICKS = 120;
    public static final float DURATION_SEC = DURATION_TICKS / 20F;
    public static final float FIRST = 2.50F;
    public static final float SECOND = 3.40F;
    public static final float ECHO = 4.02F;

    public record Pose(BondSceneView view, float hand, float guide, float pulse, float echo, float caption) {
        /** Her left cuff receives the offered wrist, then rolls it palm-up against the bow below the seam. */
        public Vec3 wrist(Vec3 leftHand, Vec3 collar) {
            Vec3 rest = new Vec3(0.38, 0.13, 0.72);
            Vec3 caught = leftHand.add(-0.057, 0.034, 0.032);
            Vec3 atBow = collar.add(0.074, -0.040 + 0.009 * pulse, 0.059 + 0.012 * pulse);
            return rest.lerp(caught.lerp(atBow, guide), hand);
        }
    }

    public static Pose sample(float t, boolean lowSen) {
        float frame = smoothstep(0, 1.10F, t) * (1 - smoothstep(4.92F, DURATION_SEC, t));
        float hand = smoothstep(0.68F, 1.41F, t) * (1 - smoothstep(4.68F, 5.35F, t));
        float guide = smoothstep(1.42F, 2.2F, t) * (1 - smoothstep(4.18F, 4.78F, t));
        float echo = lowSen ? bell(t, ECHO, 0.23F) : 0;
        float pulse = 0.78F * bell(t, FIRST, 0.28F) + bell(t, SECOND, 0.33F) + echo * 0.58F;
        float listen = smoothstep(1.22F, 2.42F, t) * (1 - smoothstep(3.86F, 4.8F, t));
        // Sit at her level, easing round to see past the wrist. Look back to her eyes before letting go.
        var eye = new Vec3(0.07 - 0.20 * listen, 0.94 - 0.13 * listen + 0.006 * pulse,
                1.16 - 0.27 * listen);
        var focus = new Vec3(0.045 * hand - 0.05 * listen, 0.73 - 0.067 * listen, 0.19 + 0.045 * hand);
        var view = new BondSceneView(frame, eye, focus, frame * (-2.3F * listen + 0.48F * pulse), 51 - 4 * listen);
        return new Pose(view, hand, guide, pulse, echo,
                smoothstep(2.24F, 2.62F, t) * (1 - smoothstep(4.48F, 4.97F, t)));
    }

    private PastRabbitEmbraceTimeline() {}
}
