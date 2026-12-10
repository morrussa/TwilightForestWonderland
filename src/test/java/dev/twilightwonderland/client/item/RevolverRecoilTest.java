package dev.twilightwonderland.client.item;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RevolverRecoilTest {
    private static final float EPSILON = 0.0001F;

    @Test
    void impulseStartsAtRestPeaksAtOneAndSettlesThroughACounterMotion() {
        for (float[] spring : new float[][]{{0.42F, 1.55F}, {0.55F, 1.90F}, {0.50F, 1.25F}}) {
            float damping = spring[0], frequency = spring[1];
            assertEquals(0.0F, RevolverRecoil.impulse(0.0F, damping, frequency), EPSILON);
            float peak = 0.0F;
            float lowest = 0.0F;
            for (float t = 0.0F; t < 8.0F; t += 0.01F) {
                float value = RevolverRecoil.impulse(t, damping, frequency);
                peak = Math.max(peak, value);
                lowest = Math.min(lowest, value);
            }
            assertEquals(1.0F, peak, 0.002F);
            assertTrue(lowest < -0.05F, "an underdamped kick must overshoot back past rest");
            assertTrue(Math.abs(RevolverRecoil.impulse(RevolverRecoil.SETTLE_TICKS, damping, frequency)) < 0.01F);
        }
    }

    @Test
    void everyChannelIsContinuousFromRestAndGoneWhenSettled() {
        assertEquals(RevolverRecoil.State.REST, RevolverRecoil.sample(-1.0F, 1.0F));
        assertEquals(RevolverRecoil.State.REST, RevolverRecoil.sample(Float.POSITIVE_INFINITY, 1.0F));
        assertEquals(RevolverRecoil.State.REST, RevolverRecoil.sample(0.0F, 0.0F));
        assertEquals(RevolverRecoil.State.REST, RevolverRecoil.sample(RevolverRecoil.SETTLE_TICKS, 1.0F));
        var first = RevolverRecoil.sample(0.0F, 1.0F);
        assertFalse(first.moving(), "the kick must start from the rest pose, not jump into it");
        var peak = RevolverRecoil.sample(0.8F, 1.0F);
        assertTrue(peak.pitch() > 25.0F && peak.back() > 0.05F && peak.rise() > 0.03F);
        // No channel may jump: every step has to stay far below its own amplitude.
        var previous = RevolverRecoil.sample(0.0F, 1.0F);
        for (float t = 0.05F; t < RevolverRecoil.SETTLE_TICKS; t += 0.05F) {
            var current = RevolverRecoil.sample(t, 1.0F);
            assertTrue(Math.abs(current.pitch() - previous.pitch()) < 8.0F, "pitch jumped at " + t);
            assertTrue(Math.abs(current.back() - previous.back()) < 0.03F, "kickback jumped at " + t);
            previous = current;
        }
    }

    @Test
    void drumLagsOneChamberAndTheFlashFadesOut() {
        assertEquals(-60.0F, RevolverRecoil.drum(0.0F), EPSILON);
        assertEquals(0.0F, RevolverRecoil.drum(2.5F), EPSILON);
        assertEquals(0.0F, RevolverRecoil.drum(-1.0F), EPSILON);
        assertEquals(1.0F, RevolverRecoil.flash(0.0F), EPSILON);
        assertTrue(RevolverRecoil.flash(1.0F) > 0.0F && RevolverRecoil.flash(1.0F) < 1.0F);
        assertEquals(0.0F, RevolverRecoil.flash(2.6F), EPSILON);
    }

    @Test
    void cameraPunchIsSofterThanTheGunAndAlsoStartsAtRest() {
        assertEquals(RevolverRecoil.Camera.REST, RevolverRecoil.camera(-1.0F, 1.0F));
        assertEquals(RevolverRecoil.Camera.REST, RevolverRecoil.camera(RevolverRecoil.SETTLE_TICKS, 1.0F));
        assertFalse(RevolverRecoil.camera(0.0F, 1.0F).moving());
        float peak = 0.0F;
        for (float t = 0.0F; t < 6.0F; t += 0.01F) peak = Math.max(peak, RevolverRecoil.camera(t, 1.0F).pitch());
        assertTrue(peak > 1.0F && peak < 2.5F, "the view punch must stay small next to the 34 degree muzzle climb");
    }
}
