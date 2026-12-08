package dev.twilightwonderland.client.item;

/** Normalized, deterministic timing shared by the renderer and the offline pose checks. */
public final class MedicinePoses {
    public static final int SUPPRESSION_TICKS = 42;
    public static final int CALM_STING_TICKS = 8;

    public record Injection(float raise, float jab, float push, float withdraw) {}
    public record Tablets(float raise, float open, float pour, float swallow, float lower) {}

    public static float clamp01(float v) {
        return Math.max(0.0F, Math.min(1.0F, v));
    }

    public static float linear(float t, float start, float end) {
        return clamp01((t - start) / (end - start));
    }

    public static float ease(float t, float start, float end) {
        float p = linear(t, start, end);
        return p * p * (3.0F - 2.0F * p);
    }

    public static float easeOut(float t, float start, float end) {
        float p = linear(t, start, end);
        float inv = 1.0F - p;
        return 1.0F - inv * inv;
    }

    public static float easeIn(float t, float start, float end) {
        float p = linear(t, start, end);
        return p * p;
    }

    /** Smooth bell pulse: 0 at start, 1 at peak, 0 at end. */
    public static float bump(float t, float start, float peak, float end) {
        if (t <= start || t >= end) return 0.0F;
        return t <= peak ? ease(t, start, peak) : 1.0F - ease(t, peak, end);
    }

    public static Injection injection(float t) {
        return new Injection(
                ease(t, 0.0F, 0.22F),
                easeOut(t, 0.28F, 0.36F),
                ease(t, 0.40F, 0.78F),
                ease(t, 0.80F, 1.0F));
    }

    /** Tiny aiming pullback right before driving the needle in. */
    public static float injectionAnticipation(float t) {
        return bump(t, 0.21F, 0.27F, 0.30F);
    }

    /** Axial needle extraction straight out of the skin before returning to idle. */
    public static float injectionPullOut(float t) {
        return ease(t, 0.80F, 0.89F);
    }

    /** Smooth return of the right hand and empty syringe back to its idle silhouette. */
    public static float injectionReturn(float t) {
        return ease(t, 0.87F, 1.0F);
    }

    /** Brief muscular flinch of the left forearm right as the needle penetrates. */
    public static float injectionArmFlinch(float t) {
        return bump(t, 0.31F, 0.35F, 0.44F);
    }

    /** Subtle downward focus pitch while aiming and injecting. */
    public static float injectionFocusTilt(float t) {
        return ease(t, 0.04F, 0.22F) * (1.0F - ease(t, 0.84F, 0.98F));
    }

    public static Tablets tablets(float t) {
        return new Tablets(
                ease(t, 0.0F, 0.15F),
                ease(t, 0.15F, 0.30F),
                ease(t, 0.32F, 0.48F),
                ease(t, 0.54F, 0.72F),
                ease(t, 0.88F, 1.0F));
    }

    /** Counterclockwise unscrew rotation while the left hand grips the cap. */
    public static float tabletCapTwist(float t) {
        return ease(t, 0.15F, 0.24F);
    }

    /** Lifting the unscrewed cap cleanly off the bottle neck. */
    public static float tabletCapLift(float t) {
        return ease(t, 0.22F, 0.32F);
    }

    /** Bottle tilted over the cupped left palm, then smoothly uprighting before swallow. */
    public static float tabletPourHold(float t) {
        return ease(t, 0.32F, 0.40F) * (1.0F - ease(t, 0.52F, 0.62F));
    }

    /** Double-tap shake of the tilted bottle while dispensing two scored tablets. */
    public static float tabletPourShake(float t) {
        return bump(t, 0.38F, 0.415F, 0.45F) + 0.85F * bump(t, 0.45F, 0.485F, 0.52F);
    }

    /** Individual tablet gravity drop progress (0 = still inside bottle, 1 = landed on palm). */
    public static float tabletDrop(float t, int index) {
        return index == 0 ? linear(t, 0.39F, 0.47F) : linear(t, 0.45F, 0.53F);
    }

    /** Smooth arc of the tablets off the tilted palm toward the mouth. */
    public static float tabletToss(float t) {
        return linear(t, 0.65F, 0.74F);
    }

    /** Left hand bringing the cap back onto the bottle before returning to idle. */
    public static float tabletRecap(float t) {
        return ease(t, 0.75F, 0.85F);
    }

    /** Crisp press-down click as the cap seats back onto the bottle neck. */
    public static float tabletRecapPress(float t) {
        return bump(t, 0.84F, 0.865F, 0.89F);
    }

    /** Subtle head-tilt back while tossing pills and swallowing. */
    public static float tabletSwallowTilt(float t) {
        return bump(t, 0.63F, 0.72F, 0.84F);
    }

    /** Overall 2.1s suppression envelope: sharp slam-in, twitchy lingering release. */
    public static float suppressionEnvelope(float elapsedTicks) {
        if (elapsedTicks < 0 || elapsedTicks >= SUPPRESSION_TICKS) return 0;
        return ease(elapsedTicks, 0, 1.5F) * (1 - ease(elapsedTicks, 3, SUPPRESSION_TICKS));
    }

    /** Initial 6-tick adrenaline/chemical shock spike for flash, FOV snap and head jolt. */
    public static float suppressionImpact(float elapsedTicks) {
        if (elapsedTicks < 0 || elapsedTicks >= 7) return 0;
        return ease(elapsedTicks, 0, 1.2F) * (1 - ease(elapsedTicks, 1.5F, 7));
    }

    /** Brief 8-tick tactile sting for calm self-injection. */
    public static float calmSting(float elapsedTicks) {
        if (elapsedTicks < 0 || elapsedTicks >= CALM_STING_TICKS) return 0;
        return ease(elapsedTicks, 0, 1) * (1 - ease(elapsedTicks, 1, CALM_STING_TICKS));
    }

    private MedicinePoses() {}
}
