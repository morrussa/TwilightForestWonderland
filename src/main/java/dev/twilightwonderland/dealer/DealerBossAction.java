package dev.twilightwonderland.dealer;

/**
 * Authoritative combat action catalog mapped 1:1 to every gameplay animation in
 * {@code assets/twilight_wonderland/animations/dealer_boss.animation.json}.
 */
public enum DealerBossAction {
    IDLE("animation.dealer_boss.idle", 0, 0, 0, true),
    EMERGE("animation.dealer_boss.emerge", 15, 0, 0, false),

    // Close-range bare-claw attacks
    CLAW_COMBO("animation.dealer_boss.claw_combo", 42, 11, 13, false),
    CLAW_LUNGE("animation.dealer_boss.claw_lunge", 26, 10, 13, false),

    // Six-chamber Devil's Revolver attacks
    REVOLVER_DRAW("animation.dealer_boss.revolver_draw", 32, 14, 14, false),
    FAN_HAMMER("animation.dealer_boss.fan_hammer", 44, 12, 30, false),

    // Card, Chip & Mobility tricks
    CARD_FAN("animation.dealer_boss.card_fan", 30, 14, 14, false),
    CHIP_TOSS("animation.dealer_boss.chip_toss", 26, 12, 12, false),
    SHADOW_STEP("animation.dealer_boss.shadow_step", 22, 10, 10, false),

    // Vulnerable reload & Phase 2 specials
    RELOAD("animation.dealer_boss.reload", 44, 0, 0, false),
    PHASE_SHIFT("animation.dealer_boss.phase_shift", 52, 26, 28, false),
    DEVILS_WAGER("animation.dealer_boss.devils_wager", 56, 44, 44, false),

    // Interactive reactions & death
    STAGGER("animation.dealer_boss.stagger", 44, 0, 0, false),
    PARRY_RECOIL("animation.dealer_boss.parry_recoil", 18, 0, 0, false),
    DEATH("animation.dealer_boss.death", 56, 0, 0, false);

    public final String animationName;
    public final int durationTicks;
    public final int activeStartTick;
    public final int activeEndTick;
    public final boolean looping;

    DealerBossAction(String animationName, int durationTicks, int activeStartTick, int activeEndTick, boolean looping) {
        this.animationName = animationName;
        this.durationTicks = durationTicks;
        this.activeStartTick = activeStartTick;
        this.activeEndTick = activeEndTick;
        this.looping = looping;
    }

    public boolean isAttack() {
        return this == CLAW_COMBO || this == CLAW_LUNGE || this == REVOLVER_DRAW
                || this == FAN_HAMMER || this == CARD_FAN || this == CHIP_TOSS
                || this == SHADOW_STEP || this == DEVILS_WAGER;
    }

    public boolean isAimingAction() {
        return this == REVOLVER_DRAW || this == FAN_HAMMER || this == DEVILS_WAGER;
    }

    public boolean isSecondComboWindow(int tick) {
        return this == CLAW_COMBO && tick >= 26 && tick <= 29;
    }
}
