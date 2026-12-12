package dev.twilightwonderland.hallucination;

import net.minecraft.util.Mth;

/**
 * Pure deterministic calculations for the Zero-Hour Watch's post-reversal hallucination tiers,
 * severity scaling, and server->client feature bitmasks.
 */
public final class HallucinationState {
    public static final int FLAG_ENTITY_DESYNC = 1 << 0;
    public static final int FLAG_BLOOD_DECALS = 1 << 1;
    public static final int FLAG_SENSORY_DISTORTION = 1 << 2;
    public static final int FLAG_FOOD_AVERSION = 1 << 3;

    public static final int MAX_TIER = 6;
    public static final int FOOD_AVERSION_MIN_TIER = 4;
    public static final int EARLY_HORROR_SEN_CEILING = 60;

    /**
     * Ambient early-game low-SEN horror severity [0.0, 0.65] active inside Wonderland even at
     * Watch Tier 0 (before Naga is slain), so players feel creeping psychological unease early.
     * Suppressed cleanly by sedation or disabling hallucinations.
     */
    public static float computeAmbientHorrorSeverity(
            int sen,
            int lowSenThreshold,
            boolean inWonderland,
            boolean sedated,
            boolean enabled,
            float configIntensity) {
        if (!enabled || sedated || !inWonderland || configIntensity <= 0.001F) return 0.0F;
        int clampedSen = Mth.clamp(sen, 0, 100);
        int ceiling = Math.max(EARLY_HORROR_SEN_CEILING, lowSenThreshold + 10);
        if (clampedSen > ceiling) return 0.0F;
        float base;
        if (clampedSen > lowSenThreshold) {
            float frac = (float) (ceiling - clampedSen) / Math.max(1.0F, ceiling - lowSenThreshold);
            base = 0.08F + frac * 0.18F; // 0.08..0.26 mild twilight cracks
        } else {
            float frac = (float) (lowSenThreshold - clampedSen) / Math.max(1.0F, lowSenThreshold);
            base = 0.34F + frac * 0.28F; // 0.34..0.62 genuine Black-Souls dread
        }
        return Mth.clamp(base * configIntensity, 0.0F, 0.68F);
    }

    public static int computeRawTier(boolean equipped, int progressMask, boolean rewinding) {
        if (!equipped) return 0;
        if (rewinding) return MAX_TIER;
        return Integer.bitCount(progressMask & 0x3F);
    }

    /**
     * Effective hallucination tier (0-6). Only sedation (syringe / tablets) suppresses it to 0;
     * raising SEN alone never cures reversed-watch hallucinations.
     */
    public static int computeEffectiveTier(boolean equipped, int progressMask, boolean rewinding,
                                           boolean sedated, boolean enabled) {
        if (!enabled || sedated) return 0;
        return computeRawTier(equipped, progressMask, rewinding);
    }

    /**
     * Returns normalized hallucination severity [0.0, 2.0]. Even at SEN=100, reversed stages produce
     * persistent baseline hallucinations; lower SEN amplifies frequency and distortion further.
     */
    public static float computeSeverity(int effectiveTier, int sen, float configIntensity) {
        if (effectiveTier <= 0 || configIntensity <= 0.001F) return 0.0F;
        float tierBase = switch (Mth.clamp(effectiveTier, 1, MAX_TIER)) {
            case 1 -> 0.20F;
            case 2 -> 0.34F;
            case 3 -> 0.50F;
            case 4 -> 0.68F;
            case 5 -> 0.85F;
            default -> 1.00F;
        };
        float clampedSen = Mth.clamp(sen, 0, 100);
        // 1.0x at SEN=100, smoothly rising up to 1.45x at SEN=0
        float senAmplifier = 1.0F + 0.45F * ((100.0F - clampedSen) / 100.0F);
        return Mth.clamp(tierBase * senAmplifier * configIntensity, 0.0F, 2.0F);
    }

    public static boolean shouldDesyncHostiles(int effectiveTier, boolean rewinding, int hostileMinStage) {
        if (effectiveTier <= 0) return false;
        return rewinding || effectiveTier >= Mth.clamp(hostileMinStage, 1, MAX_TIER);
    }

    public static boolean shouldTriggerFoodAversion(int effectiveTier, boolean enabled, boolean moduleEnabled) {
        return enabled && moduleEnabled && effectiveTier >= FOOD_AVERSION_MIN_TIER;
    }

    private HallucinationState() {}
}
