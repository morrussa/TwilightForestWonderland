package dev.twilightwonderland.combat.lich;

/**
 * Authoritative action catalog mapped 1:1 to every gameplay animation in
 * {@code assets/twilight_wonderland/animations/wonderland_lich.animation.json}.
 *
 * <p>Tick windows are derived directly from the Blockbench keyframe timestamps at 20 TPS.
 */
public enum LichAction {
    IDLE("animation.lich.p1_idle", 0, 0, 0, true),

    // Phase 1 — Crowned Spellblade
    P1_SWEEP_QUICK("animation.lich.p1_sweep_quick", 37, 13, 19, false),
    P1_SWEEP_DELAYED("animation.lich.p1_sweep_delayed", 54, 25, 32, false),
    P1_COMBO_BACKHAND("animation.lich.p1_combo_backhand", 36, 6, 13, false),
    P1_OVERHEAD_CLEAVE("animation.lich.p1_overhead_cleave", 50, 20, 27, false),
    P1_RUNE_CAST("animation.lich.p1_rune_cast", 44, 20, 28, false),

    // Universal / Interactive States
    GROUND_STOMP("animation.lich.ground_stomp", 31, 12, 15, false),
    STAGGER("animation.lich.stagger", 36, 10, 28, false),
    PHASE_TRANSITION("animation.lich.phase_transition", 64, 31, 46, false),

    // Phase 2 & 3 — Runic Berserker
    P2_DRAG_UPPERCUT("animation.lich.p2_drag_uppercut", 46, 14, 20, false),
    P2_COMBO_FRENZY("animation.lich.p2_combo_frenzy", 52, 5, 25, false),
    P2_LEAP_SLAM("animation.lich.p2_leap_slam", 56, 26, 33, false),
    P2_DELAYED_EXECUTION("animation.lich.p2_delayed_execution", 62, 31, 38, false),

    // Signature Interactive Specials (four-scepter heritage)
    RUNE_PLANT_EXTRACT("animation.lich.rune_plant_extract", 68, 29, 47, false),
    EXCALIBUR_BEAM("animation.lich.excalibur_beam", 92, 53, 71, false),

    DEATH("animation.lich.death", 68, 0, 0, false);

    public final String animationName;
    public final int durationTicks;
    public final int activeStartTick;
    public final int activeEndTick;
    public final boolean looping;

    LichAction(String animationName, int durationTicks, int activeStartTick, int activeEndTick, boolean looping) {
        this.animationName = animationName;
        this.durationTicks = durationTicks;
        this.activeStartTick = activeStartTick;
        this.activeEndTick = activeEndTick;
        this.looping = looping;
    }

    public boolean isAttack() {
        return this != IDLE && this != STAGGER && this != PHASE_TRANSITION && this != DEATH;
    }

    public boolean isActive(int tick) {
        return activeEndTick > activeStartTick && tick >= activeStartTick && tick <= activeEndTick;
    }

    public boolean isHeavyShieldBreaker() {
        return this == P1_OVERHEAD_CLEAVE || this == P2_LEAP_SLAM
                || this == P2_DELAYED_EXECUTION || this == EXCALIBUR_BEAM;
    }
}
