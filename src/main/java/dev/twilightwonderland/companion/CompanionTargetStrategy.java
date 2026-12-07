package dev.twilightwonderland.companion;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * High-level tactical AI target/behavior priority for the White Rabbit companion.
 */
public enum CompanionTargetStrategy {
    FOCUS_SMALL("focus_small", 0x7FD6FF),
    FOCUS_BOSS("focus_boss", 0xFF7B93),
    BALANCED("balanced", 0xD9B6FF),
    SURVIVAL("survival", 0x7CE89A);

    private final String id;
    private final int accentColor;

    CompanionTargetStrategy(String id, int accentColor) {
        this.id = id;
        this.accentColor = accentColor;
    }

    public String id() {
        return id;
    }

    public int accentColor() {
        return accentColor;
    }

    public String translationKey() {
        return "strategy.twilight_wonderland.companion." + id;
    }

    public String descriptionKey() {
        return "strategy.twilight_wonderland.companion." + id + ".desc";
    }

    public CompanionTargetStrategy next() {
        CompanionTargetStrategy[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public CompanionTargetStrategy previous() {
        CompanionTargetStrategy[] all = values();
        return all[(ordinal() - 1 + all.length) % all.length];
    }

    public static CompanionTargetStrategy byId(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return BALANCED;
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (CompanionTargetStrategy s : values()) {
            if (s.id.equals(norm)) return s;
        }
        return BALANCED;
    }

    public static CompanionTargetStrategy byOrdinal(int ordinal) {
        CompanionTargetStrategy[] all = values();
        if (ordinal < 0 || ordinal >= all.length) return BALANCED;
        return all[ordinal];
    }
}
