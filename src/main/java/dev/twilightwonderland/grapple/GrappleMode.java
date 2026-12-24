package dev.twilightwonderland.grapple;

import java.util.Locale;

/**
 * The two explicitly switchable operating modes of Mad Hatter's Seat-Pin Grappling Hook (留座针).
 * <ul>
 *   <li>{@link #SWING}: Default mode — high-skill-ceiling pendulum swing & slingshot engine
 *       inspired by Apex Pathfinder / Overwatch Wrecking Ball.</li>
 *   <li>{@link #SEAT_ANCHOR}: Separate manual tether mode — anchors a crimson silk thread to a
 *       reserved spot without auto-retracting; player can manually adjust length or trigger a
 *       no-look rapid pull-back at will.</li>
 * </ul>
 */
public enum GrappleMode {
    SWING("swing"),
    SEAT_ANCHOR("seat_anchor");

    private final String id;

    GrappleMode(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public GrappleMode next() {
        return this == SWING ? SEAT_ANCHOR : SWING;
    }

    public static GrappleMode byId(String raw) {
        if (raw == null || raw.isBlank()) return SWING;
        String lower = raw.toLowerCase(Locale.ROOT);
        for (GrappleMode mode : values()) {
            if (mode.id.equals(lower)) return mode;
        }
        return SWING;
    }
}
