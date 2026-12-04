package dev.twilightwonderland.combat.naga;

/** Minecraft timings, independent of the source game's damage frames. */
public enum NagaAction {
    IDLE("idle", 30, -1, -1),
    BITE("bite", 52, 13, 24),
    TAIL("tail", 58, 24, 35),
    SCATTER("scatter", 48, -1, -1),
    RESONATE("sonic", 60, 29, 32),
    CHARGE("charge", 66, 22, 40),
    COIL("coil", 100, 68, 75),
    ERUPT("erupt", 76, 38, 44),
    BURROW_VERTICAL("burrow_vertical", NagaBurrow.END, 70, 108),
    BURROW_DIAGONAL("burrow_diagonal", NagaBurrow.END, 70, 108),
    BURROW_TURN("burrow_turn", NagaBurrow.END, 70, 108),
    STAGGER("stagger", 44, -1, -1);

    public final String clip;
    public final int duration, activeStart, activeEnd;
    NagaAction(String clip, int duration, int activeStart, int activeEnd) {
        this.clip = clip;
        this.duration = duration;
        this.activeStart = activeStart;
        this.activeEnd = activeEnd;
    }
    public boolean active(int tick) {
        return activeStart >= 0 && tick >= activeStart && tick < activeEnd;
    }
    public boolean burrow() {
        return this == BURROW_VERTICAL || this == BURROW_DIAGONAL || this == BURROW_TURN;
    }
}
