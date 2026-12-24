package dev.twilightwonderland.client.grapple;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GrappleInputHandlerTest {
    @Test
    void eachPressCanOnlyPlantRecallOrCancelOnce() {
        var use = new GrappleInputHandler.Press();
        for (int press = 0; press < 3; press++) {
            int actions = 0;
            for (int tick = 0; tick < 16; tick++) {
                use.beginTick(true, 3);
                if (tick % 4 == 0 && use.consume(3)) actions++;
                assertFalse(use.consume(3), "No second dispatch in the same tick");
                assertFalse(use.releaseIfNeeded(true, 3));
            }
            assertEquals(1, actions);
            use.beginTick(false, 3);
            assertTrue(use.releaseIfNeeded(false, 3));
            assertFalse(use.releaseIfNeeded(false, 3));
        }
    }

    @Test
    void screenAndSlotChangesReleaseOnceWithoutRearmingTheHeldKey() {
        var use = new GrappleInputHandler.Press();
        use.beginTick(true, 40);
        assertTrue(use.consume(40));
        assertTrue(use.interrupt());
        assertFalse(use.interrupt());
        use.beginTick(true, 40);
        assertFalse(use.consume(40));
        use.beginTick(false, 40);
        use.beginTick(true, 40);
        assertTrue(use.consume(40));
        assertTrue(use.releaseIfNeeded(true, -1));
        use.beginTick(true, 0);
        assertFalse(use.consume(0));
        assertFalse(use.releaseIfNeeded(false, 0));
    }

    @Test
    void switchingToAHookOrMovingAimOffAnEntityIsNotAPress() {
        var use = new GrappleInputHandler.Press();
        use.beginTick(true, -1);
        assertFalse(use.consume(0));
        use.beginTick(true, 0);
        assertFalse(use.consume(0));
        use.beginTick(false, 0);
        use.beginTick(true, 0); // NPC or main-hand item consumed the real click
        use.beginTick(true, 0);
        assertFalse(use.consume(0));
        use.beginTick(false, 0);
        use.beginTick(true, 0);
        assertFalse(use.consume(1), "Slot changed during vanilla handleKeybinds");
    }

    @Test
    void queuedShortClickStillReleasesWithoutWaitingForServerSync() {
        var use = new GrappleInputHandler.Press();
        use.beginTick(false, 0);
        assertTrue(use.consume(0));
        assertTrue(use.releaseIfNeeded(false, 0));
    }
}
