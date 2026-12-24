package dev.twilightwonderland.client.hatter;

import net.minecraft.util.Mth;

/**
 * Pure deterministic 4.6-second (92-tick) first-person timeline for Mad Hatter's player-initiated
 * Lv.3 "Tea for Two / 这边还热" whisper & stolen kiss scene.
 * Relies ONLY on player ↔ Mad Hatter relative geometry (zero room/chair/furniture dependency!).
 */
public final class MadHatterTeaTimeline {
    public static final float DURATION_SEC = 4.60F;
    public static final int DURATION_TICKS = 92;

    public record Pose(
            float forwardProgress,   // peaks safely at 0.56 (breath-close face framing, zero hollow-mesh clip!)
            float verticalOffset,    // gentle dip/rise as she leans in
            float yawOffsetDeg,      // playful ear-side tilt then back to eyes
            float pitchOffsetDeg,    // subtle gaze tilt
            float rollDeg,           // playful crooked-hat warmth tilt
            float fovScale,          // smooth intimate zoom (1.0 -> 0.79 -> 1.0)
            float warmAmberAlpha,    // warm wine-crimson & golden tea candlelight glow
            float hatShadowAlpha,    // playful wide top-hat brim curtain across upper edge
            float eyelidClose,       // soft fluttering eyelashes (peaks ~0.72 during stolen kiss)
            float crimsonThreadFlash,// split-second low-SEN blood-red seat-thread & tailor-shears flash
            float heartbeatPulse     // subtle rhythmic closeness pulse
    ) {}

    public static Pose sample(float tSec, boolean lowSen) {
        float t = Mth.clamp(tSec, 0.0F, DURATION_SEC);

        // Beat 1 (0.0 -> 1.15s): She takes your cup, turns it half a circle, leans close across the steam
        float leanIn = smoothstep(0.0F, 1.15F, t);
        // Beat 2 (1.15 -> 2.75s): Crooked hat brim shields you from the room; whisper + stolen kiss
        float kissPeak = smoothstep(1.10F, 1.75F, t) * (1.0F - smoothstep(2.55F, 3.30F, t));
        // Beat 3 (3.30 -> 4.60s): Pulls back gently with a teasing grin
        float settleOut = 1.0F - smoothstep(3.25F, DURATION_SEC, t);

        float forward = Math.min(0.56F, leanIn * 0.44F * settleOut + kissPeak * 0.14F);
        float vertical = -leanIn * 0.04F * settleOut + kissPeak * 0.025F;
        float yawOff = kissPeak * -7.5F * Mth.sin(smoothstep(1.15F, 2.70F, t) * Mth.PI);
        float pitchOff = leanIn * 2.2F * settleOut + kissPeak * 2.8F;
        float roll = (leanIn * 4.5F * settleOut) - (kissPeak * 8.2F);
        float fov = Mth.lerp(Math.max(leanIn * settleOut * 0.65F, kissPeak), 1.0F, 0.79F);

        float warm = Mth.clamp(leanIn * settleOut * 0.34F + kissPeak * 0.42F, 0.0F, 0.80F);
        float hatShadow = Mth.clamp(smoothstep(0.85F, 1.55F, t) * (1.0F - smoothstep(2.75F, 3.55F, t)) * 0.68F, 0.0F, 0.75F);
        float eyelids = Mth.clamp(kissPeak * 0.74F, 0.0F, 0.78F);

        // Low-SEN Black Souls uncanny undertone: brief crimson-silk & shears glint right as eyes flutter open
        float threadFlash = lowSen ? Mth.clamp(bell(t, 2.85F, 0.24F) * 0.92F, 0.0F, 1.0F) : 0.0F;
        if (lowSen && threadFlash > 0.1F) {
            roll += threadFlash * 2.4F * Mth.sin(t * 28.0F);
        }

        float pulse = Math.max(bell(t, 1.45F, 0.22F) * 0.52F, bell(t, 2.15F, 0.24F) * 0.72F);

        return new Pose(forward, vertical, yawOff, pitchOff, roll, fov, warm, hatShadow, eyelids, threadFlash, pulse);
    }

    private static float smoothstep(float a, float b, float x) {
        if (b <= a) return x >= b ? 1.0F : 0.0F;
        float u = Mth.clamp((x - a) / (b - a), 0.0F, 1.0F);
        return u * u * (3.0F - 2.0F * u);
    }

    private static float bell(float x, float center, float radius) {
        if (radius <= 0.0F) return 0.0F;
        float d = Math.abs(x - center) / radius;
        if (d >= 1.0F) return 0.0F;
        float u = 1.0F - d;
        return u * u * (3.0F - 2.0F * u);
    }

    private MadHatterTeaTimeline() {}
}
