package dev.twilightwonderland.combat.naga;

/** One clock owns pose, telegraph, contacts, accessories and recovery. Times are server ticks. */
public enum NagaAction {
    IDLE(0, -1, -1, 0),
    BITE(88, 25, 43, 20),
    DOUBLE_BITE(106, 25, 43, 20),
    TAIL(102, 37, 67, 9),
    SCATTER(66, -1, -1, 0),
    RESONATE(92, -1, -1, 0),
    CHARGE(146, 42, 74, 11),
    STAGGER(86, -1, -1, 0),
    ROAR(92, -1, -1, 0),
    ADVANCE(54, -1, -1, 0),
    RETREAT(54, -1, -1, 0),
    STRAFE_RIGHT(54, -1, -1, 0),
    STRAFE_LEFT(54, -1, -1, 0),
    OBSERVE(20, -1, -1, 0),
    BURROW(90, -1, -1, 0),
    AIR_HUNT(92, 18, 62, 40),
    EMERGE(116, -1, -1, 0),
    TURN_LEFT(144, -1, -1, 0),
    TURN_RIGHT(144, -1, -1, 0),
    SUBMERGED(200, -1, -1, 0),
    REFUGE(16, -1, -1, 0),
    RETRACT_EXIT(116, -1, -1, 0);

    public static final int ERUPTION_WARNING = 18;

    public final int duration, activeStart, activeEnd;
    public final float damage;
    NagaAction(int duration, int activeStart, int activeEnd, float damage) {
        this.duration = duration;
        this.activeStart = activeStart;
        this.activeEnd = activeEnd;
        this.damage = damage;
    }
    public boolean locomotion() { return this == ADVANCE || this == RETREAT || this == STRAFE_LEFT || this == STRAFE_RIGHT; }
    public boolean turning() { return this == TURN_LEFT || this == TURN_RIGHT; }
    public boolean bite() { return this == BITE || this == DOUBLE_BITE; }
    public boolean concealed() { return this == SUBMERGED || this == REFUGE; }
    public int strike(int tick) {
        if (this == DOUBLE_BITE && tick >= 57 && tick < 70) return 2;
        return activeStart >= 0 && tick >= activeStart && tick < activeEnd ? 1 : 0;
    }
    public boolean active(int tick) { return strike(tick) != 0; }
    public int lastActiveTick() { return this == DOUBLE_BITE ? 70 : activeEnd; }
    public int eventTick() { return this == SCATTER ? 30 : this == RESONATE ? 28 : this == ROAR ? 24 : -1; }
    public String phase(int tick) {
        if (this == IDLE) return "idle";
        if (this == STAGGER) return "stagger";
        if (this == OBSERVE) return "observe";
        if (turning()) return tick<60?"turn_prepare":tick<92?"turn_step":tick<134?"turn_rise":"turn_settle";
        if (this == BURROW) return tick < 24 ? "burrow_warning" : "burrow";
        if (this == SUBMERGED) return "submerged";
        if (this == REFUGE) return "exit_warning";
        if (this == AIR_HUNT) return tick < ERUPTION_WARNING ? "eruption_warning" : tick < 62 ? "air_capture" : tick < 74 ? "slam" : "recovery";
        if (this == EMERGE) return "emerge";
        if (this == RETRACT_EXIT) return "exit_retract";
        if (locomotion()) return "reposition";
        if (this == DOUBLE_BITE && tick >= activeEnd && tick < 70) return tick < 57 ? "second_windup" : "active";
        int begin = activeStart < 0 ? eventTick() : activeStart;
        int end = activeEnd < 0 ? begin + (this == ROAR ? NagaRoar.WAVE_TICKS + 1 : 10) : activeEnd;
        return tick < begin ? "windup" : tick < end ? "active" : "recovery";
    }
}
