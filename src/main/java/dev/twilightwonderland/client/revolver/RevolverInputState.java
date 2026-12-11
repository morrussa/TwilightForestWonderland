package dev.twilightwonderland.client.revolver;

/** Client input transitions, independent of Minecraft input dispatch and rendering. */
final class RevolverInputState {
    static final int HOLD_TICKS = 6;
    private static final int RAISE_TICKS = 5;
    private static final int LOWER_TICKS = 6;
    private static final int FEEDBACK_TICKS = 8;

    enum Phase { IDLE, DOWN, WHEEL, TAP_RELEASED, CHOICE_RELEASED, PREPARING, READY, CONFIRM_PRESSED, CONFIRMING }
    enum Feedback { NONE, FIRED, UNAVAILABLE }

    private Phase phase = Phase.IDLE;
    private long at;
    private long deadline;
    private int choice;
    private boolean useDown;
    private boolean suppressUntilRelease;
    private Feedback feedback = Feedback.NONE;
    private long feedbackUntil;
    private float previousPose;
    private float pose;

    Phase phase() { return phase; }
    Feedback feedback() { return feedback; }
    int choice() { return choice; }
    boolean useDown() { return useDown; }
    boolean active() { return phase != Phase.IDLE; }
    boolean selfAction() {
        return phase == Phase.PREPARING || phase == Phase.READY || phase == Phase.CONFIRM_PRESSED
                || phase == Phase.CONFIRMING;
    }
    boolean blocksUse() { return active() || suppressUntilRelease; }
    boolean hasPose() { return pose > 0 || previousPose > 0; }
    boolean expired(long now) { return deadline != 0 && now >= deadline; }

    void pressMenu(long now) {
        clearPose();
        phase = Phase.DOWN;
        at = now;
    }

    boolean wheelDue(long now) {
        return phase == Phase.DOWN && now - at >= HOLD_TICKS;
    }

    void openWheel(int currentCartridge, long deadline) {
        phase = Phase.WHEEL;
        choice = currentCartridge;
        this.deadline = deadline;
    }

    boolean scroll(double delta, int choices) {
        if (phase != Phase.WHEEL || !Double.isFinite(delta) || delta == 0) return false;
        int steps = Math.max(1, (int) Math.abs(delta)) % choices;
        choice = Math.floorMod(choice + (delta > 0 ? steps : -steps), choices);
        return true;
    }

    void releaseMenu() {
        if (phase == Phase.DOWN) phase = Phase.TAP_RELEASED;
        else if (phase == Phase.WHEEL) phase = Phase.CHOICE_RELEASED;
    }

    void prepare(long deadline) {
        phase = Phase.PREPARING;
        this.deadline = deadline;
    }

    boolean authorize() {
        if (phase != Phase.PREPARING) return false;
        phase = Phase.READY;
        return true;
    }

    void confirmationSent(long deadline) {
        phase = Phase.CONFIRMING;
        this.deadline = deadline;
    }

    /** Called only for a native PRESS, never keyboard REPEAT or vanilla's held-use dispatch. */
    boolean pressUse() {
        boolean fresh = !useDown;
        useDown = true;
        if (active()) suppressUntilRelease = true;
        else if (fresh) suppressUntilRelease = false;
        if (phase == Phase.READY && fresh) phase = Phase.CONFIRM_PRESSED;
        return suppressUntilRelease;
    }

    void fenceUse(boolean bindingDown) {
        useDown |= bindingDown;
        suppressUntilRelease |= useDown;
    }

    void releaseUse() {
        useDown = false;
        suppressUntilRelease = false;
    }

    void cancel() {
        phase = Phase.IDLE;
        deadline = 0;
        feedback = Feedback.NONE;
        // Do not re-enable vanilla Use until the captured hold has ended.
    }

    void finish(Feedback result, long now) {
        cancel();
        feedback = result;
        feedbackUntil = now + FEEDBACK_TICKS;
    }

    void tickPose(long now) {
        if (now >= feedbackUntil) feedback = Feedback.NONE;
        previousPose = pose;
        boolean raised = phase == Phase.READY || phase == Phase.CONFIRM_PRESSED || phase == Phase.CONFIRMING
                || feedback == Feedback.FIRED;
        pose = raised ? Math.min(1.0F, pose + 1.0F / RAISE_TICKS) : Math.max(0.0F, pose - 1.0F / LOWER_TICKS);
    }

    float pose(float partialTick) {
        float t = Math.max(0, Math.min(1, partialTick));
        float amount = previousPose + (pose - previousPose) * t;
        return amount * amount * (3.0F - 2.0F * amount);
    }

    void clearPose() {
        previousPose = pose = 0;
        feedback = Feedback.NONE;
    }
}
