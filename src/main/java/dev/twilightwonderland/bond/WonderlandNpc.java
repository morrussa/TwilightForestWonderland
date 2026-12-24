package dev.twilightwonderland.bond;

import java.util.Locale;

/**
 * Unified roster of bondable characters and factions across Twilight Wonderland.
 * {@link #WHITE_RABBIT} bridges directly to {@code CompanionRecord.bond()} so Time Rabbit
 * calibration and the wider NPC affinity framework share one single source of truth.
 */
public enum WonderlandNpc {
    WHITE_RABBIT("white_rabbit", "npc.twilight_wonderland.white_rabbit"),
    PAST_RABBIT("past_rabbit", "npc.twilight_wonderland.past_rabbit"),
    MAD_HATTER("mad_hatter", "npc.twilight_wonderland.mad_hatter"),
    SIX_OCLOCK_TOWN("six_oclock_town", "npc.twilight_wonderland.six_oclock_town");

    private final String id;
    private final String translationKey;

    WonderlandNpc(String id, String translationKey) {
        this.id = id;
        this.translationKey = translationKey;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return translationKey;
    }

    public static WonderlandNpc byId(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String lower = raw.toLowerCase(Locale.ROOT);
        for (WonderlandNpc npc : values()) {
            if (npc.id.equals(lower)) return npc;
        }
        return null;
    }
}
