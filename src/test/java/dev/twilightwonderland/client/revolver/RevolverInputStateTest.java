package dev.twilightwonderland.client.revolver;

import dev.twilightwonderland.client.revolver.RevolverInputState.Feedback;
import dev.twilightwonderland.client.revolver.RevolverInputState.Phase;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class RevolverInputStateTest {
    @Test
    void shortPressQueuesAttachmentsOnlyOnRelease() {
        var input = new RevolverInputState();
        input.pressMenu(10);
        assertEquals(Phase.DOWN, input.phase());
        assertFalse(input.wheelDue(10 + RevolverInputState.HOLD_TICKS - 1));
        assertFalse(input.scroll(1, 5));
        input.releaseMenu();
        assertEquals(Phase.TAP_RELEASED, input.phase());
        assertFalse(input.wheelDue(100));
    }

    @Test
    void wheelDefaultsToCurrentCartridgeAndAppliesOnlyOnRelease() {
        var input = new RevolverInputState();
        input.pressMenu(10);
        assertTrue(input.wheelDue(10 + RevolverInputState.HOLD_TICKS));
        input.openWheel(2, 60);
        assertEquals(2, input.choice());
        assertTrue(input.scroll(2, 5));
        assertEquals(4, input.choice());
        assertTrue(input.scroll(1, 5));
        assertEquals(0, input.choice());
        assertTrue(input.scroll(-1, 5));
        assertEquals(4, input.choice());
        assertEquals(Phase.WHEEL, input.phase());
        input.releaseMenu();
        assertEquals(Phase.CHOICE_RELEASED, input.phase());
        assertFalse(input.scroll(1, 5));
        assertEquals(4, input.choice());
        assertTrue(input.expired(60));
    }

    @Test
    void losingContextWhileHoldingMenuNeverAppliesTheSelection() {
        var input = new RevolverInputState();
        input.pressMenu(2);
        input.openWheel(0, 30);
        input.scroll(-1, 5);
        input.cancel();
        input.releaseMenu();
        assertEquals(Phase.IDLE, input.phase());
        assertFalse(input.authorize());
    }

    @Test
    void previouslyHeldUseCannotConfirmAndItsRepeatCannotLeak() {
        var input = new RevolverInputState();
        assertFalse(input.pressUse()); // An ordinary press from before V.
        input.pressMenu(0);
        input.fenceUse(true);
        input.prepare(40);
        assertTrue(input.authorize());
        input.fenceUse(true); // Held-use dispatch and keyboard repeat can only fence, not confirm.
        assertTrue(input.pressUse()); // A duplicate press without release still isn't an edge.
        assertEquals(Phase.READY, input.phase());
        assertTrue(input.useDown());
        assertTrue(input.blocksUse());
        input.releaseUse();
        assertTrue(input.pressUse());
        assertEquals(Phase.CONFIRM_PRESSED, input.phase());
        input.confirmationSent(60);
        assertFalse(input.authorize());
        input.finish(Feedback.FIRED, 12);
        assertTrue(input.blocksUse());
        input.releaseUse();
        assertFalse(input.blocksUse());
        assertFalse(input.pressUse()); // Next real press gets vanilla's normal action.
    }

    @Test
    void pressDuringAuthorizationIsFencedNotBufferedEvenIfReleasedBeforeTheReply() {
        var input = new RevolverInputState();
        input.prepare(40);
        assertTrue(input.pressUse());
        input.releaseUse();
        assertTrue(input.authorize());
        assertEquals(Phase.READY, input.phase());
        assertFalse(input.useDown());
        assertTrue(input.pressUse());
        assertEquals(Phase.CONFIRM_PRESSED, input.phase());
    }

    @Test
    void cancelBetweenFreshPressAndCommitKeepsVanillaFenced() {
        var input = new RevolverInputState();
        input.prepare(40);
        input.authorize();
        assertTrue(input.pressUse());
        assertEquals(Phase.CONFIRM_PRESSED, input.phase());
        input.cancel();
        assertEquals(Phase.IDLE, input.phase());
        assertTrue(input.blocksUse());
        input.releaseUse();
        // Release and re-press may happen within the same client tick.
        assertFalse(input.pressUse());
    }

    @Test
    void feedbackMaintainsPoseBeforeSmoothBoundedReturn() {
        var input = new RevolverInputState();
        input.prepare(50);
        input.tickPose(1);
        assertEquals(0, input.pose(1));
        input.authorize();
        input.tickPose(2);
        assertTrue(input.pose(0) < input.pose(0.5F) && input.pose(0.5F) < input.pose(1));
        input.pressUse();
        input.confirmationSent(60);
        input.finish(Feedback.FIRED, 2);
        for (int i = 3; i <= 9; i++) input.tickPose(i);
        assertEquals(1, input.pose(1));
        assertEquals(Feedback.FIRED, input.feedback());
        input.tickPose(10);
        assertEquals(Feedback.NONE, input.feedback());
        assertTrue(input.pose(0) > input.pose(0.5F) && input.pose(0.5F) > input.pose(1));
        for (int i = 11; i <= 18; i++) input.tickPose(i);
        assertEquals(0, input.pose(1));
        assertFalse(input.hasPose());
    }
}
