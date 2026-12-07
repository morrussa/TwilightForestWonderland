package dev.twilightwonderland.companion;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * Combat engagement style for the White Rabbit companion: Melee vs Ranged.
 */
public enum CompanionCombatStyle {
    MELEE("melee", 0xF5B971),
    RANGED("ranged", 0x8CE3FF);

    private final String id;
    private final int accentColor;

    CompanionCombatStyle(String id, int accentColor) {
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
        return "combat_style.twilight_wonderland.companion." + id;
    }

    public String descriptionKey() {
        return "combat_style.twilight_wonderland.companion." + id + ".desc";
    }

    public CompanionCombatStyle toggle() {
        return this == MELEE ? RANGED : MELEE;
    }

    public static CompanionCombatStyle byId(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return MELEE;
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (CompanionCombatStyle s : values()) {
            if (s.id.equals(norm)) return s;
        }
        return MELEE;
    }

    public static CompanionCombatStyle byOrdinal(int ordinal) {
        CompanionCombatStyle[] all = values();
        if (ordinal < 0 || ordinal >= all.length) return MELEE;
        return all[ordinal];
    }
}
