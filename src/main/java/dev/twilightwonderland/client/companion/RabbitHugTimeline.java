package dev.twilightwonderland.client.companion;

import net.minecraft.util.Mth;

/**
 * Pure deterministic timeline for the White Rabbit Hug / High-Calibration Kiss ->
 * Eldritch Stumble-Pass-Through -> Silent Realization sequence. All durations are in seconds.
 */
public final class RabbitHugTimeline {
    public static final float HUG_PASS_THROUGH_SEC = 1.75F;
    public static final float HUG_DURATION_SEC = 3.55F;
    public static final int HUG_PASS_THROUGH_TICKS = 35;
    public static final int HUG_DURATION_TICKS = 71;

    public static final float KISS_PASS_THROUGH_SEC = 2.55F;
    public static final float KISS_DURATION_SEC = 4.35F;
    public static final int KISS_PASS_THROUGH_TICKS = 51;
    public static final int KISS_DURATION_TICKS = 87;

    public record Pose(
            float forwardProgress, // 0 = start eye, ~0.68..0.88 = intimate embrace/kiss, >1.0 = stumbled past center
            float verticalOffset,  // camera Y offset in blocks
            float yawOffsetDeg,    // subtle head tilt / post-stumble glance back over shoulder
            float pitchOffsetDeg,  // additive pitch (positive = look down)
            float rollDeg,         // camera roll in degrees (intimate tilt -> dizzy stumble roll)
            float fovScale,        // 1.0 = normal; narrows in intimacy, snaps wide in non-Euclidean pass-through
            float warmAlpha,       // velvety rose-crimson warmth during embrace/kiss
            float veinAlpha,       // creeping capillary/abyssal vein border (Hallucination vein_vignette)
            float blurStrength,    // GPU double-vision & chromatic defocus (GuillotinePostEffect)
            float eyelidClose,     // 0 = open, 1 = closed curved eyelids (tender half-close -> pass-through blink)
            float blackoutAlpha    // brief abyssal indigo-black fold at the exact instant bodies overlap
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

        // Beat 1: Tender drawing-in (intimate closeness, soft narrowed FOV, subtle dreamy blur)
        float approach = smoothstep(0.0F, 0.92F, t);
        float forward = approach * 0.66F;
        float yOff = -approach * 0.09F;
        float yawOff = 0.0F;
        float pitch = approach * 6.5F;
        float roll = approach * 2.4F;
        float fov = Mth.lerp(approach, 1.0F, 0.88F);
        float warm = smoothstep(0.18F, 0.95F, t) * (1.0F - smoothstep(passAt - 0.22F, passAt + 0.14F, t)) * 0.28F;
        float vein = smoothstep(0.55F, passAt - 0.10F, t) * (1.0F - smoothstep(passAt + 0.55F, total - 0.15F, t)) * 0.42F;
        float blur = smoothstep(0.45F, passAt, t) * (1.0F - smoothstep(passAt + 0.35F, total - 0.20F, t)) * 0.46F;
        float eyelids = smoothstep(0.45F, passAt - 0.28F, t) * 0.32F * (1.0F - smoothstep(passAt + 0.18F, passAt + 0.65F, t));

        // Beat 2 (Lv.3 Kiss): Intoxicatingly close lean-in, tender half-shut eyes, rose warmth bleeding into abyssal veins
        if (kiss) {
            float kissIn = smoothstep(0.95F, 1.55F, t);
            float kissHold = kissIn * (1.0F - smoothstep(2.15F, passAt - 0.08F, t));
            forward += kissIn * 0.19F;
            yOff += kissHold * 0.05F;
            pitch += kissHold * 5.0F;
            roll -= kissHold * 5.6F;
            fov = Mth.lerp(kissHold, fov, 0.80F);
            warm = Math.max(warm, kissHold * 0.46F);
            vein = Math.max(vein, smoothstep(1.30F, 2.20F, t) * (1.0F - smoothstep(passAt + 0.65F, total - 0.10F, t)) * 0.64F);
            blur = Math.max(blur, kissHold * 0.62F);
            eyelids = Math.max(eyelids, kissHold * 0.58F);
        }

        // Beat 3: Hollow non-Euclidean phase-slip — solidity gives way, stumbling straight through her silhouette
        float stumbleStart = passAt - 0.30F;
        float stumble = smoothstep(stumbleStart, passAt + 0.28F, t);
        float stumblePeak = bell(t, passAt + 0.08F, 0.32F);
        float settle = smoothstep(passAt + 0.30F, passAt + 1.05F, t);

        forward = Mth.lerp(stumble, forward, 1.24F);
        forward = Mth.lerp(settle, forward, 1.00F);

        yOff += -stumblePeak * 0.29F + (1.0F - settle) * stumble * -0.08F;
        pitch += stumblePeak * 21.0F;
        roll += stumblePeak * 13.5F * Mth.sin((t - stumbleStart) * 5.0F + 0.85F);

        // Non-Euclidean vertigo dolly-zoom right at overlap
        float dolly = bell(t, passAt + 0.04F, 0.26F);
        fov = Mth.lerp(dolly, fov, 1.15F);
        fov = Mth.lerp(settle, fov, 1.0F);

        // Double-vision surge & brief abyssal fold (no bright cartoon flash)
        float slipSurge = bell(t, passAt, 0.24F);
        blur = Math.max(blur, slipSurge * 1.15F);
        vein = Math.max(vein, bell(t, passAt + 0.14F, 0.46F) * 0.78F);
        eyelids = Math.max(eyelids, bell(t, passAt + 0.02F, 0.22F) * 0.84F);
        float blackout = bell(t, passAt, 0.13F) * 0.88F;

        // Beat 4: Silent uncanny realization — glance back over shoulder at empty air, then dip gaze toward own hands
        float glanceBack = bell(t, passAt + 0.82F, 0.56F);
        float lookHands = smoothstep(passAt + 0.95F, passAt + 1.45F, t) * (1.0F - smoothstep(total - 0.25F, total, t));
        yawOff += glanceBack * 42.0F;
        pitch += lookHands * 16.0F;

        return new Pose(
                forward,
                yOff,
                yawOff,
                pitch,
                roll,
                fov,
                Mth.clamp(warm, 0.0F, 1.0F),
                Mth.clamp(vein, 0.0F, 1.0F),
                Mth.clamp(blur, 0.0F, 1.35F),
                Mth.clamp(eyelids, 0.0F, 1.0F),
                Mth.clamp(blackout, 0.0F, 1.0F)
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
