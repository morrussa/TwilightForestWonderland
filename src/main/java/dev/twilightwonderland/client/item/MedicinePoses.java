package dev.twilightwonderland.client.item;

/** Normalized, deterministic timing shared by the renderer and the offline pose checks. */
public final class MedicinePoses {
    public static final int SUPPRESSION_TICKS = 42;
    public static final int CALM_STING_TICKS = 8;

    public record Injection(float raise, float jab, float push, float withdraw) {}
    public record Tablets(float raise, float open, float pour, float swallow, float lower) {}

    public static float ease(float t, float start, float end) {
        float p = Math.max(0, Math.min(1, (t - start) / (end - start)));
        return p * p * (3 - 2 * p);
    }

    public static Injection injection(float t) {
        return new Injection(ease(t, 0, .24F), ease(t, .28F, .36F),
                ease(t, .40F, .78F), ease(t, .84F, 1));
    }

    public static Tablets tablets(float t) {
        return new Tablets(ease(t, 0, .18F), ease(t, .16F, .32F),
                ease(t, .34F, .48F), ease(t, .53F, .70F), ease(t, .80F, 1));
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
