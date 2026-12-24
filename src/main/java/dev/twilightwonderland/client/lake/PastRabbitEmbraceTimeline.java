package dev.twilightwonderland.client.lake;

import net.minecraft.util.Mth;

/**
 * Pure deterministic 4.8-second (96-tick) first-person timeline for Past Rabbit's player-initiated
 * Lv.3 "Sunken Warmth / 23:59的拥抱" silent underwater embrace, forehead touch & fingertip kiss.
 * Relies ONLY on player ↔ Past Rabbit relative geometry (zero room/terrain dependency!).
 */
public final class PastRabbitEmbraceTimeline {
    public static final float DURATION_SEC = 4.80F;
    public static final int DURATION_TICKS = 96;

    public record Pose(
            float forwardProgress,   // gentle drift to 0.54 in front of her face (zero hollow-mesh clip!)
            float verticalOffset,    // soft underwater buoyancy bob
            float yawOffsetDeg,      // tender gaze sway
            float pitchOffsetDeg,    // gentle forehead-rest dip
            float rollDeg,           // quiet tilted comfort roll
            float fovScale,          // smooth narrowing into quiet closeness (1.0 -> 0.80 -> 1.0)
            float aquaWarmthAlpha,   // deep seafoam & pale rose warmth veil
            float bubbleShimmer,     // rising silent bubble-light veil intensity
            float eyelidClose,       // peaceful soft eyelid close (peaks ~0.76 during forehead rest)
            float sutureFlashAlpha,  // brief low-SEN delicate throat-suture / 23:59 pulse shimmer
            float heartPulse         // quiet slow submerged heartbeat
    ) {}

    public static Pose sample(float tSec, boolean lowSen) {
        float t = Mth.clamp(tSec, 0.0F, DURATION_SEC);

        // Beat 1 (0.0 -> 1.35s): Slow buoyant drift closer as she quietly lowers her hands from her throat
        float approach = smoothstep(0.0F, 1.35F, t);
        // Beat 2 (1.35 -> 3.15s): Forehead rests softly together, fingertips brush lips, warm bubbles rise
        float embracePeak = smoothstep(1.25F, 2.00F, t) * (1.0F - smoothstep(2.90F, 3.65F, t));
        // Beat 3 (3.65 -> 4.80s): Gentle drift back with serene lingering seafoam glow
        float settle = 1.0F - smoothstep(3.45F, DURATION_SEC, t);

        float forward = Math.min(0.54F, approach * 0.42F * settle + embracePeak * 0.13F);
        float buoyancy = Mth.sin(t * 2.1F) * 0.025F;
        float vertical = -approach * 0.05F * settle + buoyancy;
        float yawOff = embracePeak * 4.0F * Mth.sin(smoothstep(1.30F, 3.00F, t) * Mth.PI);
        float pitchOff = approach * 3.0F * settle + embracePeak * 2.2F;
        float roll = approach * -3.5F * settle + embracePeak * 6.8F;
        float fov = Mth.lerp(Math.max(approach * settle * 0.60F, embracePeak), 1.0F, 0.80F);

        float aquaWarmth = Mth.clamp(approach * settle * 0.32F + embracePeak * 0.44F, 0.0F, 0.82F);
        float bubbles = Mth.clamp(smoothstep(0.45F, 1.60F, t) * settle * 0.85F, 0.0F, 0.90F);
        float eyelids = Mth.clamp(embracePeak * 0.76F, 0.0F, 0.80F);

        // Low-SEN Black Souls undertone: fleeting silver-blue 23:59 suture shimmer right as warmth peaks
        float sutureFlash = lowSen ? Mth.clamp(bell(t, 2.95F, 0.28F) * 0.86F, 0.0F, 1.0F) : 0.0F;
        float pulse = Math.max(bell(t, 1.75F, 0.28F) * 0.48F, bell(t, 2.45F, 0.30F) * 0.66F);

        return new Pose(forward, vertical, yawOff, pitchOff, roll, fov,
                aquaWarmth, bubbles, eyelids, sutureFlash, pulse);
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

    private PastRabbitEmbraceTimeline() {}
}
