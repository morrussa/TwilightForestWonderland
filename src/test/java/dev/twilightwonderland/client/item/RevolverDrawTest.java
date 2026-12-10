package dev.twilightwonderland.client.item;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RevolverDrawTest {
    @Test
    void firstDisplayedFrameStartsTheDrawEvenAfterTheVanillaHandOff() {
        var playback = new RevolverDraw.Playback();
        assertEquals(RevolverDraw.Offset.REST, playback.shown(100.5, false));
        assertEquals(RevolverDraw.sample(0), playback.shown(103.75, true));
        assertEquals(RevolverDraw.sample(2.5F), playback.shown(106.25, false)); // NBT sync, same slot
        assertEquals(RevolverDraw.Offset.REST, playback.shown(150, true));
        playback.reset();
        assertEquals(RevolverDraw.sample(0), playback.shown(216.5, true));
    }

    @Test
    void oneTurnShowsTheProfileBeforeTheFreeHandCatchesTheGrip() {
        var start = RevolverDraw.sample(0);
        assertTrue(start.y() < -0.5F && start.z() > 0.2F);
        assertEquals(0.0F, start.roll());
        var middle = RevolverDraw.sample(4.0F);
        assertTrue(middle.roll() > 110 && middle.roll() < 250 && middle.yaw() > 35);
        assertEquals(0.0F, middle.brace());
        var caught = RevolverDraw.sample(8);
        assertTrue(caught.roll() > 360 && caught.roll() < 370 && caught.brace() > 0);
        assertEquals(1.0F, RevolverDraw.sample(11).brace());
        assertEquals(RevolverDraw.Offset.REST, RevolverDraw.sample(-1));
        assertEquals(RevolverDraw.Offset.REST, RevolverDraw.sample(Float.POSITIVE_INFINITY));
    }

    @Test
    void drawOvershootsAndSlowsIntoRestWithoutAPopAtTheBoundary() {
        boolean overshoot = false;
        var prev = RevolverDraw.sample(0);
        for (int i = 1; i <= 240; i++) {
            var curr = RevolverDraw.sample(i / 20.0F);
            double angle = Math.IEEEremainder(curr.roll() - prev.roll(), 360);
            assertTrue(Math.abs(angle) < 5 && Math.abs(curr.y() - prev.y()) < 0.04F);
            overshoot |= curr.y() > 0.0F;
            prev = curr;
        }
        assertTrue(overshoot);
        assertEquals(RevolverDraw.Offset.REST, prev);
    }
}
