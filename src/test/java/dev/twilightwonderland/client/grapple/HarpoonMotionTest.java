package dev.twilightwonderland.client.grapple;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HarpoonMotionTest {
    @Test void lineLeavesOnceAndReelsInBeforeTheCatchKicks() {
        float out = 0, back = 1;
        for (int frame = 0; frame <= 160; frame++) {
            float t = frame / 20F;
            var cast = HarpoonMotion.cast(t, .5F, false);
            var reel = HarpoonMotion.retract(t);
            assertTrue(cast.flight() >= out && cast.flight() <= 1);
            assertTrue(reel.flight() <= back && reel.flight() >= 0);
            assertEquals(0, cast.friction());
            if (t < HarpoonMotion.RETURN) assertEquals(1, reel.friction());
            out = cast.flight();
            back = reel.flight();
        }
        assertEquals(1, out);
        assertEquals(0, back);
        assertTrue(HarpoonMotion.retract(4).lock() > .9F);
        assertEquals(HarpoonMotion.REST, HarpoonMotion.retract(8));
    }

    @Test void recallingAnExistingSeatDoesNotFireAgain() {
        var haul = HarpoonMotion.cast(0, 0, true);
        assertEquals(1, haul.flight());
        assertEquals(1, haul.friction());
        assertEquals(1, haul.load());
    }
}
