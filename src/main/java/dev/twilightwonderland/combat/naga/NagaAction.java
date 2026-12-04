package dev.twilightwonderland.combat.naga;

/** One clock owns pose, telegraph, contacts, accessories and recovery. Times are server ticks. */
public enum NagaAction {
    IDLE(0, -1, -1, 0),
    BITE(62, 24, 32, 6),
    CLOSE_BITE(62, 24, 32, 6),
    TAIL(76, 30, 46, 6),
    SCATTER(66, -1, -1, 0),
    RESONATE(68, -1, -1, 0),
    CHARGE(86, 32, 48, 8),
    STAGGER(36, -1, -1, 0);

    public final int duration, activeStart, activeEnd;
    public final float damage;
    NagaAction(int duration, int activeStart, int activeEnd, float damage) {
        this.duration = duration;
        this.activeStart = activeStart;
        this.activeEnd = activeEnd;
        this.damage = damage;
    }
    public boolean active(int tick) { return activeStart >= 0 && tick >= activeStart && tick < activeEnd; }
    public String phase(int tick) {
        if (this == IDLE) return "idle";
        if (this == STAGGER) return "stagger";
        int begin = activeStart < 0 ? 28 : activeStart, end = activeEnd < 0 ? 38 : activeEnd;
        return tick < begin ? "windup" : tick < end ? "active" : "recovery";
    }
}
