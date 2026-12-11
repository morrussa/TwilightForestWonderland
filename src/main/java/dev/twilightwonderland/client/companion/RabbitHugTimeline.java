package dev.twilightwonderland.client.companion;

import net.minecraft.util.Mth;

/**
 * Pure deterministic timeline for the Eldritch White Rabbit Hug / High-Calibration Lv.3 Kiss ->
 * Abyssal 00:00 Retinal Fold & Stumble-Pass-Through -> 152° Empty-Air Glance-Back & Hand Realization.
 * All durations are in seconds.
 */
public final class RabbitHugTimeline {
    public static final float HUG_PASS_THROUGH_SEC = 1.75F;
    public static final float HUG_DURATION_SEC = 4.25F;
    public static final int HUG_PASS_THROUGH_TICKS = 35;
    public static final int HUG_DURATION_TICKS = 85;

    public static final float KISS_PASS_THROUGH_SEC = 2.55F;
    public static final float KISS_DURATION_SEC = 5.05F;
    public static final int KISS_PASS_THROUGH_TICKS = 51;
    public static final int KISS_DURATION_TICKS = 101;

    public record Pose(
            float forwardProgress,  // 0 = start eye; stops at ~0.58/0.66 pre-fold (zero hollow clip!), slips past 1.0 behind blackout
            float verticalOffset,   // camera Y offset in blocks
            float yawOffsetDeg,     // head tilt -> dramatic ~152 deg whip-back glance over shoulder at empty air
            float pitchOffsetDeg,   // additive pitch (positive = look down)
            float rollDeg,          // camera roll in degrees (intimate tilt -> violent dizzy stumble roll)
            float fovScale,         // narrows intensely during kiss (0.72), snaps wide in vertigo dolly-zoom (1.24)
            float warmAlpha,        // velvety wine-crimson warmth during embrace/kiss
            float veinAlpha,        // creeping arterial/abyssal capillary veins (vein_vignette)
            float blurStrength,     // GPU double-vision & chromatic split (GuillotinePostEffect)
            float eyelidClose,      // 0 = open, 1 = fully shut curved eyelids
            float blackoutAlpha,    // 1.0 opaque abyssal indigo-black fold hiding the non-Euclidean pass-through
            float clockAlpha,       // phantom eldritch 00:00 gothic clockface overlay intensity
            float clockSnapZero,    // 0 = trembling near midnight, 1 = violently locked to 00:00
            float fractureAlpha,    // radial glass-fracture & crimson pupil retinal afterimage burned into the dark fold
            float pulseShock,       // rhythmic heartbeat/eldritch pulse ring intensity
            boolean hideCompanion   // hides the rabbit entity once blackout/eyelids are opaque so mesh NEVER clips camera
    ) {}

    public static int durationTicks(boolean kiss) {
        return kiss ? KISS_DURATION_TICKS : HUG_DURATION_TICKS;
    }

    public static int passThroughTicks(boolean kiss) {
        return kiss ? KISS_PASS_THROUGH_TICKS : HUG_PASS_THROUGH_TICKS;
    }

    public static Pose sample(float tSec, boolean kiss) {
        float total = kiss ? KISS_DURATION_SEC : HUG_DURATION_SEC;
        float passAt = kiss ? KISS_PASS_THROUGH_SEC : HUG_PASS_THROUGH_SEC;
        float t = Mth.clamp(tSec, 0.0F, total);

        // Beat 1: Tender drawing-in (stops strictly in front of her face — NEVER clips inside hollow head/collar!)
        float approach = smoothstep(0.0F, 0.90F, t);
        float forward = approach * 0.56F;
        float yOff = -approach * 0.04F;
        float yawOff = 0.0F;
        float pitch = approach * 2.5F;
        float roll = approach * 3.0F;
        float fov = Mth.lerp(approach, 1.0F, 0.84F);

        float warm = smoothstep(0.15F, 0.88F, t) * (1.0F - smoothstep(passAt - 0.16F, passAt + 0.08F, t)) * 0.34F;
        float vein = smoothstep(0.45F, passAt - 0.12F, t) * (1.0F - smoothstep(passAt + 0.70F, total - 0.30F, t)) * 0.44F;
        float blur = smoothstep(0.40F, passAt - 0.05F, t) * (1.0F - smoothstep(passAt + 0.50F, total - 0.30F, t)) * 0.44F;
        float eyelids = smoothstep(0.45F, passAt - 0.34F, t) * 0.28F * (1.0F - smoothstep(passAt + 0.18F, passAt + 0.55F, t));
        float clockAlpha = smoothstep(0.65F, passAt - 0.16F, t) * (1.0F - smoothstep(passAt + 0.28F, passAt + 0.75F, t)) * 0.34F;

        // Subtle, feverish heartbeat pulses synced with audio beats
        float pulse = bell(t, 0.38F, 0.18F) * 0.32F + bell(t, 0.92F, 0.20F) * 0.48F;

        // Beat 2 (Lv.3 High-Calibration Kiss):
        // Tender, feverish closeness — genuine fairytale warmth intertwined with quiet creeping dread (Black Souls tone)
        if (kiss) {
            float kissIn = smoothstep(0.92F, 1.50F, t);
            float kissHold = kissIn * (1.0F - smoothstep(2.22F, passAt - 0.08F, t));
            forward += kissIn * 0.10F; // peaks at 0.66 — breath-close face view with zero mesh penetration
            yOff += kissHold * 0.03F;
            pitch += kissHold * 1.4F;
            roll -= kissHold * 5.8F;
            fov = Mth.lerp(kissHold, fov, 0.78F);
            warm = Math.max(warm, kissHold * 0.52F);
            vein = Math.max(vein, smoothstep(1.20F, 2.10F, t) * (1.0F - smoothstep(passAt + 0.75F, total - 0.25F, t)) * 0.68F);
            blur = Math.max(blur, kissHold * 0.64F);
            eyelids = Math.max(eyelids, kissHold * 0.50F);
            clockAlpha = Math.max(clockAlpha, kissHold * 0.48F);
            pulse = Math.max(pulse, bell(t, 1.32F, 0.22F) * 0.62F + bell(t, 1.90F, 0.26F) * 0.78F);

            // Delicate breath-held shiver right before solidity slips away
            float tremor = smoothstep(1.75F, passAt - 0.10F, t) * (1.0F - smoothstep(passAt - 0.04F, passAt + 0.12F, t));
            roll += tremor * 1.1F * Mth.sin(t * 32.0F);
            pitch += tremor * 0.5F * Mth.cos(t * 28.0F);
        }

        // Beat 3: The Abyssal 00:00 Fold & Non-Euclidean Stumble Pass-Through
        // CRITICAL: Eyelids slam 100% shut & blackout hits 1.0 BEFORE forward crosses 0.70 -> 1.32,
        // and the rabbit hides behind the opaque fold so ZERO hollow geometry ever clips the camera!
        float foldIn = smoothstep(passAt - 0.20F, passAt - 0.07F, t);
        float foldOut = 1.0F - smoothstep(passAt + 0.11F, passAt + 0.27F, t);
        float blackout = Mth.clamp(foldIn * foldOut, 0.0F, 1.0F);
        eyelids = Math.max(eyelids, Mth.clamp(smoothstep(passAt - 0.24F, passAt - 0.08F, t)
                * (1.0F - smoothstep(passAt + 0.14F, passAt + 0.42F, t)), 0.0F, 1.0F));

        // Slip forward strictly during the opaque fold, then stumble violently out the far side!
        float stumble = smoothstep(passAt - 0.08F, passAt + 0.24F, t);
        float stumblePeak = bell(t, passAt + 0.18F, 0.36F);
        float settle = smoothstep(passAt + 0.36F, passAt + 1.05F, t);

        forward = Mth.lerp(stumble, forward, 1.30F);
        forward = Mth.lerp(settle, forward, 1.00F);

        yOff += -stumblePeak * 0.34F + (1.0F - settle) * stumble * -0.09F;
        pitch += stumblePeak * 23.0F;
        roll += stumblePeak * 16.0F * Mth.sin((t - (passAt - 0.10F)) * 5.6F + 0.7F);

        // Forceful non-Euclidean vertigo dolly-zoom right as eyes snap back open on the far side!
        float dolly = bell(t, passAt + 0.16F, 0.34F);
        fov = Mth.lerp(dolly, fov, 1.24F);
        fov = Mth.lerp(settle, fov, 1.0F);

        // High-impact optical double-vision & chromatic split across the phase-slip (while keeping pre-kiss face clear!)
        float slipSurge = bell(t, passAt + 0.06F, 0.36F);
        blur = Math.max(blur, slipSurge * 1.38F);
        vein = Math.max(vein, bell(t, passAt + 0.22F, 0.56F) * 0.88F);

        // Commanding 00:00 clockface + full-screen radial fracture afterimage burned into the pitch-black fold!
        float afterimage = bell(t, passAt + 0.02F, 0.21F);
        clockAlpha = Math.max(clockAlpha, afterimage * 1.00F);
        float clockSnapZero = smoothstep(passAt - 0.12F, passAt - 0.01F, t);
        float fractureAlpha = Mth.clamp(bell(t, passAt + 0.02F, 0.23F) * 1.05F
                + (kiss ? bell(t, 1.96F, 0.26F) * 0.28F : 0.0F), 0.0F, 1.0F);
        pulse = Math.max(pulse, bell(t, passAt + 0.02F, 0.18F) * 0.95F);

        // Beat 4A: Uncanny empty-air realization — whip 152° back over shoulder to stare at the empty air where she stood!
        float glanceBack = smoothstep(passAt + 0.44F, passAt + 0.80F, t)
                * (1.0F - smoothstep(passAt + 1.28F, passAt + 1.72F, t));
        yawOff += glanceBack * 152.0F;
        // Brief micro-tremor of dread while staring at empty space
        roll += glanceBack * 2.2F;

        // Beat 4B: Slowly turn back forward and dip gaze +28° down toward your newly pale lace-sleeved hands
        float lookHands = smoothstep(passAt + 1.48F, passAt + 1.92F, t)
                * (1.0F - smoothstep(total - 0.34F, total, t));
        pitch += lookHands * 28.0F;

        // Final inside-your-own-chest pulse during hand reveal
        pulse = Math.max(pulse, bell(t, passAt + 1.80F, 0.22F) * 0.42F);

        // Hide the rabbit entity cleanly once opaque fold covers the screen (zero hollow-mesh clipping!)
        boolean hideCompanion = t >= passAt - 0.09F;

        return new Pose(
                forward,
                yOff,
                yawOff,
                pitch,
                roll,
                fov,
                Mth.clamp(warm, 0.0F, 1.0F),
                Mth.clamp(vein, 0.0F, 1.0F),
                Mth.clamp(blur, 0.0F, 1.45F),
                Mth.clamp(eyelids, 0.0F, 1.0F),
                Mth.clamp(blackout, 0.0F, 1.0F),
                Mth.clamp(clockAlpha, 0.0F, 1.0F),
                Mth.clamp(clockSnapZero, 0.0F, 1.0F),
                Mth.clamp(fractureAlpha, 0.0F, 1.0F),
                Mth.clamp(pulse, 0.0F, 1.0F),
                hideCompanion
        );
    }

    public static float smoothstep(float edge0, float edge1, float x) {
        if (edge1 <= edge0) return x >= edge1 ? 1.0F : 0.0F;
        float t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    public static float bell(float t, float center, float halfWidth) {
        if (halfWidth <= 0.0F) return 0.0F;
        float d = Math.abs(t - center) / halfWidth;
        if (d >= 1.0F) return 0.0F;
        float u = 1.0F - d;
        return u * u * (3.0F - 2.0F * u);
    }

    private RabbitHugTimeline() {}
}
