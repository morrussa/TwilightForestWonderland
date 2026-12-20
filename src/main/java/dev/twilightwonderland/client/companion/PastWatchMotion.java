package dev.twilightwonderland.client.companion;

import net.minecraft.util.Mth;

/** An open face: the short hand stays at midnight and the long one is stuck one minute short. */
final class PastWatchMotion {
    static final float JAMMED = -6.0F;
    private float previousNeedle = JAMMED, needle = JAMMED;
    private float previousLift, lift;

    void reset() {
        previousLift = lift = 0;
        previousNeedle = needle = JAMMED;
    }

    void tick(boolean rewinding, boolean listening) {
        previousLift = lift;
        lift = Mth.lerp(0.32F, lift, rewinding || listening ? 1 : 0);
        previousNeedle = needle;
        if (rewinding) {
            needle -= 24;
        } else if (needle < JAMMED) {
            // Finish the last revolution backwards instead of snapping forward when the cast ends.
            float remaining = (360 - (JAMMED - needle) % 360) % 360;
            if (remaining > 0) {
                needle -= Math.min(remaining, 32);
            } else {
                previousNeedle = needle = JAMMED;
            }
        }
    }

    PocketWatchMotion.Pose sample(float partialTick, float age) {
        float raised = Mth.lerp(partialTick, previousLift, lift);
        return new PocketWatchMotion.Pose(0.30F + 0.70F * raised, 0,
                Mth.lerp(partialTick, previousNeedle, needle), -2 * raised,
                Mth.sin(age * 0.14F) * (0.55F + raised), raised * 0.43F,
                raised * (0.7F + 0.25F * Mth.cos(age * 0.5F)), PocketWatchMotion.Signal.IDLE);
    }
}
