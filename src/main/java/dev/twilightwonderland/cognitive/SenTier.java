package dev.twilightwonderland.cognitive;

import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.world.entity.player.Player;

/**
 * Unified three-band SEN perception tier shared across all "Cognitive Dissonance" boss encounters.
 *
 * <p>Every player sees at least one unmistakable glimpse of a Boss's human form; SEN governs how
 * clearly, how long, and how closely that other reality persists.
 */
public enum SenTier {
    /** High sanity (> 65): fleeting, hazy glimpses; beast reality dominates quickly. */
    HIGH,
    /** Mid sanity (lowThreshold+1 .. 65): clear first sightings and unmistakable combat flashes. */
    MID,
    /** Low sanity (<= lowThreshold, default 30): prolonged observation, clear human reveals, extra death beats. */
    LOW;

    public static final int DEFAULT_LOW_THRESHOLD = 30;
    public static final int HIGH_SEN_FLOOR = 66;

    public static SenTier classify(int sen) {
        return classify(sen, configuredLowThreshold());
    }

    public static SenTier classify(int sen, int lowThreshold) {
        int clampedLow = Math.max(0, Math.min(HIGH_SEN_FLOOR - 1, lowThreshold));
        if (sen <= clampedLow) {
            return LOW;
        }
        if (sen >= HIGH_SEN_FLOOR) {
            return HIGH;
        }
        return MID;
    }

    public static SenTier ofPlayer(Player player) {
        return classify(PlayerSen.get(player));
    }

    public static int configuredLowThreshold() {
        try {
            if (WonderlandConfig.LOW_SEN_THRESHOLD != null && WonderlandConfig.SPEC.isLoaded()) {
                return WonderlandConfig.LOW_SEN_THRESHOLD.get();
            }
        } catch (IllegalStateException ignored) {
            // Unit tests without a loaded Forge config fall back cleanly to the default threshold.
        }
        return DEFAULT_LOW_THRESHOLD;
    }
}
