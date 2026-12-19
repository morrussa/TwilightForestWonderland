package dev.twilightwonderland.combat.lich;

/**
 * Authoritative action catalog mapped 1:1 to every gameplay animation in
 * {@code assets/twilight_wonderland/animations/wonderland_lich.animation.json}.
 *
 * <p>Tick windows are derived directly from the Blockbench keyframe timestamps at 20 TPS.
 */
public enum LichAction {
    IDLE("animation.lich.p1_idle", 0, 0, 0, true),

    // Pre-combat Studio Staging & Awakening Choreography (Painter -> Blackout -> Runic Giant)
    DORMANT_PAINTER("animation.lich.p1_idle", 0, 0, 0, true),
    AWAKEN_GLANCE("animation.lich.p1_idle", 22, 0, 0, false),
    AWAKEN_BLACKOUT("animation.lich.p1_idle", 14, 0, 0, false),
    AWAKEN_DRAW_SWORD("animation.lich.awaken_draw", 28, 0, 0, false),

    // Phase 1 — Crowned Spellblade
    P1_SWEEP_QUICK("animation.lich.p1_sweep_quick", 37, 16, 18, 7),
    P1_SWEEP_DELAYED("animation.lich.p1_sweep_delayed", 54, 28, 30, 10),
    P1_COMBO_BACKHAND("animation.lich.p1_combo_backhand", 36, 8, 10, 5),
    P1_OVERHEAD_CLEAVE("animation.lich.p1_overhead_cleave", 50, 23, 25, 10),
    P1_RUNE_CAST("animation.lich.p1_rune_cast", 44, 20, 28, false),

    // Universal / Interactive States
    GROUND_STOMP("animation.lich.ground_stomp", 31, 14, 14, false),
    STAGGER("animation.lich.stagger", 36, 10, 28, false),
    PHASE_TRANSITION("animation.lich.phase_transition", 64, 31, 46, false),

    // Phase 2 & 3 — Runic Berserker
    P2_DRAG_UPPERCUT("animation.lich.p2_drag_uppercut", 46, 17, 19, 8),
    P2_COMBO_FRENZY("animation.lich.p2_combo_frenzy", 52, 8, 10, 5),
    P2_LEAP_SLAM("animation.lich.p2_leap_slam", 56, 28, 28, 18),
    P2_DELAYED_EXECUTION("animation.lich.p2_delayed_execution", 62, 34, 36, 12),

    // Signature Interactive Specials (four-scepter heritage)
    RUNE_PLANT_EXTRACT("animation.lich.rune_plant_extract", 68, 29, 47, false),
    EXCALIBUR_BEAM("animation.lich.excalibur_beam", 92, 53, 71, false),

    // Grab & Execution Sequence (small/medium shoulder check vs peer-sized heavy takedown ->
    // Twilight Blink -> pulsing upright drag walk -> horizontal cleave + guillotine apex hold impale ->
    // 3 escalating boot-on-hilt stomps + viscous ribcage-tug rip-out)
    GRAB_SLAM("animation.lich.grab_slam", 40, 12, 14, 7),
    GRAB_SLAM_HEAVY("animation.lich.grab_slam_heavy", 42, 11, 13, 6),
    GRAB_SLOW_WALK("animation.lich.grab_slow_walk", 32, 0, 0, true),
    GRAB_PLANT("animation.lich.grab_plant", 27, 21, 24, false),
    GRAB_EXECUTE("animation.lich.grab_execute", 76, 15, 45, false),
    GRAB_RECOVER("animation.lich.grab_recover", 25, 0, 0, false),

    DEATH("animation.lich.death", 68, 0, 0, false),
    PARRY_RECOIL("animation.lich.parry_recoil", 18, 0, 0, false),
    GRAB_MISS("animation.lich.grab_miss", 30, 0, 0, false);

    public final String animationName;
    public final int durationTicks;
    public final int activeStartTick;
    public final int activeEndTick;
    public final boolean looping;
    public final int commitLead;

    LichAction(String animationName, int durationTicks, int activeStartTick, int activeEndTick, boolean looping) {
        this(animationName, durationTicks, activeStartTick, activeEndTick, looping, 0);
    }

    LichAction(String animationName, int durationTicks, int activeStartTick, int activeEndTick, int commitLead) {
        this(animationName, durationTicks, activeStartTick, activeEndTick, false, commitLead);
    }

    LichAction(String animationName, int durationTicks, int activeStartTick, int activeEndTick, boolean looping, int commitLead) {
        this.animationName = animationName;
        this.durationTicks = durationTicks;
        this.activeStartTick = activeStartTick;
        this.activeEndTick = activeEndTick;
        this.looping = looping;
        this.commitLead = commitLead;
    }

    public boolean isStudioIntro() {
        return this == DORMANT_PAINTER || this == AWAKEN_GLANCE
                || this == AWAKEN_BLACKOUT || this == AWAKEN_DRAW_SWORD;
    }

    public boolean isAttack() {
        return this != IDLE && !isStudioIntro() && this != STAGGER && this != PHASE_TRANSITION
                && this != DEATH && this != GRAB_RECOVER && this != PARRY_RECOIL && this != GRAB_MISS;
    }

    public boolean isGrabAction() {
        return this == GRAB_SLAM || this == GRAB_SLAM_HEAVY || this == GRAB_SLOW_WALK
                || this == GRAB_PLANT || this == GRAB_EXECUTE || this == GRAB_RECOVER || this == GRAB_MISS;
    }

    public boolean isActive(int tick) {
        return activeStartTick > 0 && tick >= activeStartTick && tick <= activeEndTick
                || this == P2_COMBO_FRENZY && tick >= 21 && tick <= 23
                || this == GRAB_SLAM_HEAVY && tick >= 20 && tick <= 22;
    }

    public boolean isHeavyShieldBreaker() {
        return this == P1_OVERHEAD_CLEAVE || this == P2_LEAP_SLAM
                || this == P2_DELAYED_EXECUTION || this == EXCALIBUR_BEAM
                || this == GRAB_SLAM || this == GRAB_SLAM_HEAVY
                || this == GRAB_PLANT || this == GRAB_EXECUTE;
    }
}
