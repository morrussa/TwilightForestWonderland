package dev.twilightwonderland.scale;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared scale tier math and client/server scale registry used by {@link PlayerScaleSystem},
 * {@link PlayerScaleNetwork}, client rendering, and {@code PlayerScaleMixin}.
 */
public final class PlayerScaleState {
    public static final int MIN_TIER = -2;
    public static final int MAX_TIER = 2;

    private static final Map<UUID, Float> SERVER_SCALES = new ConcurrentHashMap<>();
    private static final Map<UUID, Float> CLIENT_SCALES = new ConcurrentHashMap<>();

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
        if (player == null) return 1.0F;
        Map<UUID, Float> map = player.level().isClientSide ? CLIENT_SCALES : SERVER_SCALES;
        return map.getOrDefault(player.getUUID(), 1.0F);
    }

    public static void setServerScale(UUID uuid, float scale) {
        if (Math.abs(scale - 1.0F) < 0.001F) {
            SERVER_SCALES.remove(uuid);
        } else {
            SERVER_SCALES.put(uuid, scale);
        }
    }

    public static void setClientScale(UUID uuid, float scale) {
        if (Math.abs(scale - 1.0F) < 0.001F) {
            CLIENT_SCALES.remove(uuid);
        } else {
            CLIENT_SCALES.put(uuid, scale);
        }
    }

    public static float getClientScale(UUID uuid) {
        return CLIENT_SCALES.getOrDefault(uuid, 1.0F);
    }

    public static void clearServer() {
        SERVER_SCALES.clear();
    }

    public static void clearClient() {
        CLIENT_SCALES.clear();
    }

    public static void removeServer(UUID uuid) {
        SERVER_SCALES.remove(uuid);
    }

    private PlayerScaleState() {}
}
