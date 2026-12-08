package dev.twilightwonderland.client.guillotine;

/**
 * Pure-math choreography for the first-person guillotine cinematic.
 * Zero Minecraft client dependencies so it can be unit-tested cleanly.
 *
 * Local guillotine coordinates (blocks, centred at core bottom-centre):
 *   +X = right (facing.getClockWise())
 *   +Y = up
 *   +Z = back (facing.getOpposite(), towards head basket)
 *   -Z = front (facing, towards approach steps & entrance)
 *
 * Timeline (seconds, 20 ticks/s):
 *   0.00 - 0.80 : Dazed onset, first heavy blink, FOV narrows
 *   0.80 - 3.70 : Stumbling dreamy walk up the steps onto the raised deck (2 long blinks)
 *   3.70 - 4.35 : Dropping to knees & resting head inside the lunette; upper stock clamps shut at 4.22s
 *   4.35 - 5.32 : Dread stillness staring into the stained basket, then helpless glance up at the suspended blade
 *   5.32 - 5.60 : Release lever snaps, blade screams downward; cold flash -> hard cut to pure black at 5.60s
 *   5.60 - 6.20+: Pure black hold until server transfers to Overworld and triggers WakeUp
 */
public final class GuillotineCinematicTimeline {
    public static final float TRANSFER_TIME = 6.20F;
    public static final float BLACKOUT_TIME = 5.60F;
    public static final float WAKE_DURATION = 1.85F;
    public static final float QUICK_BLINK_DURATION = 0.70F;

    public record Pose(
            double localX, double localY, double localZ,
            float yawOffsetDeg, float pitchDeg, float rollDeg,
            float fovScale,
            float eyelidClose,
            float blurStrength,
            float flashAlpha,
            float blackoutAlpha
    ) {}

    /** Evaluates the exact camera pose and post-effect weights at elapsed seconds {@code t} (t >= 0). */
    public static Pose sampleMain(float t) {
        t = Math.max(0.0F, t);

        // 1. Position spline in guillotine local space (in blocks from core bottom-centre)
        double lx, ly, lz;
        if (t < 0.90F) {
            float u = smootherstep(0.0F, 0.90F, t);
            lx = 0.0;
            ly = lerp(1.62, 1.66, u);
            lz = lerp(-3.05, -2.35, u);
        } else if (t < 2.30F) {
            // Climbing lower step onto platform
            float u = smootherstep(0.90F, 2.30F, t);
            lx = Math.sin(u * Math.PI * 2.0) * 0.07;
            ly = lerp(1.66, 2.06, u) + Math.abs(Math.sin(u * Math.PI * 2.0)) * 0.055;
            lz = lerp(-2.35, -1.30, u);
        } else if (t < 3.65F) {
            // Stepping up to kneeling bench
            float u = smootherstep(2.30F, 3.65F, t);
            lx = -Math.sin(u * Math.PI * 1.5) * 0.05;
            ly = lerp(2.06, 1.96, u) + Math.abs(Math.sin(u * Math.PI * 2.0)) * 0.04;
            lz = lerp(-1.30, -0.78, u);
        } else if (t < 4.30F) {
            // Kneeling and leaning neck into the curved lunette (upper stock clamps at 4.22s)
            float u = smootherstep(3.65F, 4.30F, t);
            lx = 0.0;
            ly = lerp(1.96, 1.44, u);
            lz = lerp(-0.78, -0.46, u);
        } else if (t < 4.70F) {
            // Resting inside the clamped lunette staring down into the stained basket
            float breathe = (float) Math.sin((t - 4.30F) * 2.4F) * 0.006F;
            lx = 0.0;
            ly = 1.44 + breathe;
            lz = -0.46;
        } else {
            // Slight terrified crane-back inside the collar so the overhead razor blade & 00:00 clock are cleanly framed
            float u = smootherstep(4.70F, 5.10F, t);
            float breathe = (float) Math.sin((t - 4.30F) * 2.8F) * 0.006F;
            lx = 0.0;
            ly = 1.44 + breathe;
            lz = lerp(-0.46, -0.52, u);
        }

        // 2. Look orientation (relative to looking straight along +Z toward the basket & far wall)
        float yawOff;
        float pitch;
        float roll;
        if (t < 3.65F) {
            float sway = (float) (Math.sin(t * 1.65F) * 3.6F + Math.sin(t * 0.72F + 1.1F) * 2.0F);
            float walkRoll = (float) (Math.sin(t * 2.15F) * 4.4F + Math.cos(t * 0.95F) * 1.8F);
            yawOff = sway;
            // Begin looking up at the towering blade & 00:00 clock (-20 deg), then drowsily dip toward steps & bench
            float basePitch = t < 1.85F
                    ? lerpF(-20.0F, 5.0F, smootherstep(0.0F, 1.85F, t))
                    : lerpF(5.0F, 17.0F, smootherstep(1.85F, 3.65F, t));
            pitch = basePitch + (float) Math.sin(t * 3.1F) * 2.6F;
            roll = walkRoll;
        } else if (t < 4.65F) {
            // Bowing into the lunette, staring downward into the stained wicker basket as the collar clamps shut
            float u = smootherstep(3.65F, 4.32F, t);
            yawOff = lerpF((float) Math.sin(3.65F * 1.65F) * 3.6F, 0.0F, u);
            pitch = lerpF(17.0F, 28.0F, u);
            roll = lerpF(2.8F, 0.3F, u);
            // Visceral clamp impact jolt right at 4.22s
            if (t >= 4.18F) {
                float f = bell(t, 4.25F, 0.11F);
                pitch += f * 4.5F;
                roll += f * 3.2F;
            }
        } else if (t < 5.32F) {
            // Slowly craning eyes steeply upward to stare straight at the suspended diagonal razor blade & 00:00 clock
            float up = smootherstep(4.65F, 5.18F, t);
            pitch = lerpF(28.0F, -71.0F, up) + (float) Math.sin(t * 11.0F) * 0.45F;
            yawOff = (float) Math.sin(t * 1.9F) * 1.0F;
            roll = (float) Math.sin(t * 1.5F) * 1.4F;
        } else {
            // Blade release! Eyes locked steeply up as gleaming steel accelerates straight down the frame
            float u = smootherstep(5.32F, 5.60F, t);
            pitch = lerpF(-71.0F, -62.0F, u) + (float) Math.sin(t * 38.0F) * 1.2F;
            yawOff = (float) Math.sin(t * 30.0F) * 0.9F;
            roll = (float) Math.cos(t * 26.0F) * 2.0F;
        }

        // 3. Heavy drowsy blinking (organic eyelid closures across the walk & kneeling)
        float blink1 = blinkPulse(t, 0.35F, 0.62F, 1.05F, 0.90F);
        float blink2 = blinkPulse(t, 1.62F, 2.02F, 2.52F, 0.98F); // Long dissociative blink while climbing
        float blink3 = blinkPulse(t, 3.02F, 3.36F, 3.74F, 0.92F); // Kneeling transition blink
        float blink4 = blinkPulse(t, 4.46F, 4.64F, 4.86F, 0.62F); // Brief dazed squint before gazing up at blade
        // Constant heavy-lidded droop baseline (eases slightly during upward blade stare so steel reads crystal clear)
        float heavyLids = t < 4.70F
                ? lerpF(0.14F, 0.25F, clamp01(t / 4.2F))
                : (t < 5.56F ? lerpF(0.25F, 0.16F, smootherstep(4.70F, 5.20F, t)) : 0.0F);
        float eyelidClose = clamp01(Math.max(heavyLids, Math.max(Math.max(blink1, blink2), Math.max(blink3, blink4))));

        // 4. Dreamy optical blur & tunnel-vision FOV narrowing
        float blurBase = t < 5.60F ? (0.36F + 0.32F * clamp01(t / 3.8F)) : 0.0F;
        float blurWave = (float) (0.12F * Math.sin(t * 1.9F) + 0.16F * eyelidClose);
        float blurStrength = clamp01(blurBase + blurWave);

        float fovNarrow = lerpF(1.0F, 0.85F, smootherstep(0.0F, 4.4F, t));
        float fovBreath = (float) Math.sin(t * 2.1F) * 0.016F;
        float fovSnap = t > 5.32F ? -smootherstep(5.32F, 5.58F, t) * 0.09F : 0.0F;
        float fovScale = fovNarrow + fovBreath + fovSnap;

        // 5. Cold silver-blue razor flash (5.50 - 5.60s) -> instantaneous absolute blackness (5.60s+)
        float flashAlpha = t < BLACKOUT_TIME ? bell(t, 5.56F, 0.065F) * 0.82F : 0.0F;
        float blackoutAlpha = t >= BLACKOUT_TIME ? 1.0F : 0.0F;

        return new Pose(lx, ly, lz, yawOff, pitch, roll, fovScale, eyelidClose, blurStrength, flashAlpha, blackoutAlpha);
    }

    /** Evaluates the Overworld waking-up fade (t from 0 to WAKE_DURATION). */
    public static Pose sampleWakeUp(float t) {
        t = clamp01(t / WAKE_DURATION) * WAKE_DURATION;
        // First 0.42s stays pure black while Overworld settles, then eyes drowsily open
        float blackout = t < 0.42F ? 1.0F : (1.0F - smootherstep(0.42F, 1.05F, t));
        float eyelid = t < 0.42F ? 1.0F : (1.0F - smootherstep(0.42F, 1.65F, t));
        // Subtle second flutter-blink while regaining focus
        eyelid = clamp01(Math.max(eyelid, blinkPulse(t, 1.18F, 1.34F, 1.56F, 0.48F)));
        float blur = 1.0F - smootherstep(0.45F, WAKE_DURATION, t);
        float roll = (1.0F - smootherstep(0.42F, WAKE_DURATION, t)) * 3.8F * (float) Math.sin(t * 2.4F);
        float pitch = (1.0F - smootherstep(0.42F, WAKE_DURATION, t)) * 6.0F;
        float fovScale = lerpF(0.90F, 1.0F, smootherstep(0.42F, WAKE_DURATION, t));
        return new Pose(0, 0, 0, 0, pitch, roll, fovScale, eyelid, blur * 0.75F, 0.0F, blackout);
    }

    /** Evaluates the short, crisp return blink on repeat guillotine interactions. */
    public static Pose sampleQuickBlink(float t) {
        float close = blinkPulse(t, 0.0F, 0.24F, QUICK_BLINK_DURATION, 1.0F);
        float blur = close * 0.45F;
        float fov = 1.0F - close * 0.06F;
        return new Pose(0, 0, 0, 0, 0, 0, fov, close, blur, 0.0F, close * 0.65F);
    }

    public static float blinkPulse(float t, float start, float peak, float end, float strength) {
        if (t <= start || t >= end) return 0.0F;
        if (t <= peak) return smootherstep(start, peak, t) * strength;
        return (1.0F - smootherstep(peak, end, t)) * strength;
    }

    public static float bell(float t, float center, float radius) {
        float d = Math.abs(t - center) / radius;
        if (d >= 1.0F) return 0.0F;
        float x = 1.0F - d * d;
        return x * x;
    }

    public static float smootherstep(float edge0, float edge1, float x) {
        float t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * t * (t * (t * 6.0F - 15.0F) + 10.0F);
    }

    public static float clamp01(float v) {
        return Math.max(0.0F, Math.min(1.0F, v));
    }

    public static double lerp(double a, double b, float t) {
        return a + (b - a) * t;
    }

    public static float lerpF(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private GuillotineCinematicTimeline() {}
}
