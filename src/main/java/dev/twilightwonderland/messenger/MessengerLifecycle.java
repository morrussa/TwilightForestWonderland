package dev.twilightwonderland.messenger;

/** Bounded, terminal encounter clock. No world scans, wall-clock timers or client authority. */
public final class MessengerLifecycle {
    public static final int LINE_TICKS = 65;
    public static final int LINE_COUNT = 4;
    public static final int FADE_TICKS = 32;
    public enum Phase { WAITING, TALKING, LEAVING, FINISHED }

    private final int lifetime;
    private Phase phase = Phase.WAITING;
    private int age;
    private int conversation;
    private int fade;
    private boolean gift;

    public MessengerLifecycle(int lifetime) {
        this.lifetime = Math.max(1, lifetime);
    }

    public boolean beginTalk(boolean calm) {
        if (!calm || phase != Phase.WAITING) return false;
        conversation = 0;
        phase = Phase.TALKING;
        return true;
    }

    /** Returns the next dialogue line index, or -1. Line zero is sent when interaction succeeds. */
    public int tick(boolean available, boolean calm, boolean withinConversation) {
        if (phase == Phase.FINISHED) return -1;
        if (phase == Phase.LEAVING) {
            if (++fade >= FADE_TICKS) phase = Phase.FINISHED;
            return -1;
        }
        if (++age >= lifetime || !available) {
            leave(false);
            return -1;
        }
        if (phase != Phase.TALKING) return -1;
        if (!calm || !withinConversation) {
            phase = Phase.WAITING;
            conversation = 0;
            return -1;
        }
        conversation++;
        if (conversation >= LINE_TICKS * LINE_COUNT) {
            leave(true);
            return -1;
        }
        return conversation % LINE_TICKS == 0 ? conversation / LINE_TICKS : -1;
    }

    public void leave(boolean reward) {
        if (phase == Phase.LEAVING || phase == Phase.FINISHED) return;
        gift = reward;
        phase = Phase.LEAVING;
        fade = 0;
    }

    public void finishWithoutReward() {
        gift = false;
        phase = Phase.FINISHED;
    }

    public Phase phase() { return phase; }
    public int fade() { return fade; }
    public boolean gift() { return gift; }
}
