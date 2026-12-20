package dev.twilightwonderland.client.companion;

import net.minecraft.util.Mth;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PastWatchMotionTest {
    @Test
    void neverSpinsForwardAtTheSeamAndStopsAt2359() {
        var motion = new PastWatchMotion();
        float previous = motion.sample(1, 0).needle();
        assertEquals(-6, previous);
        for (int i = 0; i < 100; i++) {
            motion.tick(true, false);
            assertEquals(-12, motion.sample(0.5F, i).needle() - previous, 0.001F);
            float current = motion.sample(1, i).needle();
            assertEquals(-24, current - previous, 0.001F);
            previous = current;
        }
        for (int i = 0; i < 14; i++) {
            motion.tick(false, false);
            float current = motion.sample(1, i).needle();
            assertTrue(Mth.wrapDegrees(current - previous) <= 0);
            assertTrue(Mth.wrapDegrees(motion.sample(.5F, i).needle() - previous) <= 0);
            previous = current;
        }
        assertEquals(-6, previous);
    }

    @Test
    void normalUseRaisesWristButDoesNotRewind() {
        var motion = new PastWatchMotion();
        for (int i = 0; i < 12; i++) motion.tick(false, true);
        assertTrue(motion.sample(1, 0).lift() > 0.95F);
        assertEquals(-6, motion.sample(1, 0).needle());
        motion.tick(true, false);
        motion.reset();
        assertEquals(-6, motion.sample(0, 0).needle());
    }
}
