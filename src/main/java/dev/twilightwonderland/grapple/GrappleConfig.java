package dev.twilightwonderland.grapple;

/**
 * Central tuning parameters for Mad Hatter's dual-mode Grappling Hook (留座针).
 * Kept pure (no Minecraft runtime dependencies) so physics unit tests share the exact constants.
 */
public final class GrappleConfig {
    // ── Reach & Range ──
    public static final double BASE_SWING_RANGE = 24.0D;
    public static final double HATTER_PERK_RANGE_BONUS = 4.0D;
    public static final double BASE_SEAT_PLANT_RANGE = 18.0D;
    public static final double BASE_TETHER_MAX_LENGTH = 24.0D;
    public static final double BROOCH_TETHER_BONUS = 6.0D;
    public static final double MIN_TETHER_LENGTH = 2.0D;
    public static final double TETHER_SCROLL_STEP = 1.5D;
    public static final double TETHER_SNAP_MARGIN = 2.5D;

    // ── Swing Mode (Pathfinder / Wrecking Ball feel) ──
    /** Initial launch tug magnitude toward the anchor so takeoff clears the ground cleanly. */
    public static final double SWING_INITIAL_PULL = 0.56D;
    public static final double SWING_INITIAL_LIFT = 0.24D;
    /** Base inward winch acceleration per tick when pulling straight without strong lateral strafe. */
    public static final double SWING_STRAIGHT_PULL = 0.145D;
    /** Lighter inward tension while carving a wide lateral pendulum arc. */
    public static final double SWING_CARVE_PULL = 0.055D;
    /** Lateral air-strafe + look-steering tangential thrust per tick. */
    public static final double SWING_STRAFE_ACCEL = 0.088D;
    public static final double SWING_LOOK_STEER_ACCEL = 0.052D;
    /** Fraction of outward radial speed converted into tangential pendulum speed (Pathfinder energy preservation). */
    public static final double PENDULUM_ENERGY_CONSERVATION = 0.86D;
    /** Soft ceiling on total swing speed (blocks/tick) to keep traversal exhilarating yet safe for chunk loading. */
    public static final double SWING_MAX_SPEED = 1.65D;
    /** Jump slingshot release vertical burst & horizontal momentum multiplier. */
    public static final double JUMP_SLINGSHOT_Y = 0.40D;
    public static final double JUMP_SLINGSHOT_HORIZ_MULT = 1.08D;
    /** Maximum angle between look vector and anchor vector before look-steering yields to look-break. */
    public static final double STEER_MAX_ANGLE_DEG = 85.0D;
    public static final double LOOK_BREAK_ANGLE_DEG = 112.0D;
    /** Minimum ticks before look-break or close-arrival detach triggers, preventing instant cancel on click. */
    public static final int SWING_GRACE_TICKS = 5;
    public static final int SWING_MAX_DURATION_TICKS = 110;
    public static final double SWING_ARRIVAL_DIST = 1.85D;

    // ── Straight-Pull Ledge Mantle Assist ──
    public static final double LEDGE_HORIZ_RADIUS = 2.75D;
    public static final double LEDGE_BELOW_MAX = 2.35D;
    public static final double LEDGE_MANTLE_UP_VEL = 0.50D;
    public static final double LEDGE_MANTLE_FORWARD_VEL = 0.36D;

    // ── Seat-Anchor Mode (留座模式 — manual tether, NO auto-retract) ──
    /** Elastic restoring strength when player walks past target tether length or shortens rope via scroll. */
    public static final double TETHER_REEL_STRENGTH = 0.26D;
    public static final double TETHER_MAX_REEL_SPEED = 0.72D;
    /** Rapid no-look pull-back speed (blocks/tick) toward the reserved seat. */
    public static final double PULLBACK_SPEED = 1.28D;
    public static final double PULLBACK_UP_LIFT = 0.14D;
    public static final double PULLBACK_ARRIVAL_DIST = 1.65D;
    public static final int PULLBACK_MAX_TICKS = 60;
    public static final int PULLBACK_BLOCKED_LIMIT_TICKS = 10;

    // ── Dynamic Cooldowns ──
    public static final int SWING_MIN_COOLDOWN_TICKS = 24;   // 1.2s for short hops
    public static final int SWING_MAX_COOLDOWN_TICKS = 90;   // 4.5s for full cross-arena slingshots
    public static final int SEAT_PULLBACK_COOLDOWN_TICKS = 36; // 1.8s after rapid return
    public static final double HATTER_PERK_COOLDOWN_MULT = 0.85D; // -15% cooldown at Mad Hatter Lv.1

    // ── Fall Damage Safety Threshold ──
    /** Minimum vertical braking/lift under tension required before fallDistance is safely cleared. */
    public static final double FALL_ARREST_DELTA_Y = 0.12D;

    private GrappleConfig() {}
}
