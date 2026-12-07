package dev.twilightwonderland.scale;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/** Mushroom gameplay tiers. Pehkui owns dimensions, rendering, persistence and synchronization. */
public final class PlayerScaleState {
    public static final int MIN_TIER = -2;
    public static final int MAX_TIER = 2;

    public static float scaleForTier(int tier) {
        return switch (Mth.clamp(tier, MIN_TIER, MAX_TIER)) {
            case -2 -> 0.40F;
            case -1 -> 0.55F;
            case 1 -> 1.50F;
            case 2 -> 1.80F;
            default -> 1.00F;
        };
    }

    /** Health modifier scales directly with body scale delta: +50%/+80% when grown, -45%/-60% when shrunk. */
    public static double healthMultiplierForTier(int tier) {
        return switch (Mth.clamp(tier, MIN_TIER, MAX_TIER)) {
            case -2 -> -0.60D;
            case -1 -> -0.45D;
            case 1 -> 0.50D;
            case 2 -> 0.80D;
            default -> 0.0D;
        };
    }

    public static double speedMultiplierForTier(int tier) {
        return switch (Mth.clamp(tier, MIN_TIER, MAX_TIER)) {
            case -2 -> 0.22D;
            case -1 -> 0.15D;
            case 1 -> -0.08D;
            case 2 -> -0.14D;
            default -> 0.0D;
        };
    }

    public static double knockbackResistanceForTier(int tier) {
        return switch (Mth.clamp(tier, MIN_TIER, MAX_TIER)) {
            case 1 -> 0.30D;
            case 2 -> 0.50D;
            default -> 0.0D;
        };
    }

    public static double stepHeightAdditionForTier(int tier) {
        return switch (Mth.clamp(tier, MIN_TIER, MAX_TIER)) {
            case 1 -> 0.40D;
            case 2 -> 0.75D;
            default -> 0.0D;
        };
    }

    public static int cooldownForMaxTier(int baseCooldownTicks, int peakAbsTier) {
        if (peakAbsTier >= 2) {
            return (baseCooldownTicks * 4) / 3;
        }
        return baseCooldownTicks;
    }

    public static float getScale(Player player) {
        return player == null ? 1.0F : WonderlandScale.get(player);
    }

    private PlayerScaleState() {}
}
