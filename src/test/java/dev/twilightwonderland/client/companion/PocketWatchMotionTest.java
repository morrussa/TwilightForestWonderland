package dev.twilightwonderland.client.companion;

import dev.twilightwonderland.client.companion.PocketWatchCommandWheel.Sector;
import dev.twilightwonderland.client.companion.PocketWatchMotion.Decision;
import dev.twilightwonderland.client.companion.PocketWatchMotion.Phase;
import dev.twilightwonderland.client.companion.PocketWatchMotion.Signal;
import dev.twilightwonderland.companion.CompanionTasks;
import net.minecraft.util.Mth;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PocketWatchMotionTest {
    @Test
    void dialTracksTheWheelOrderAndConfirmedTasks() {
        Sector[] order = {Sector.TOGGLE, Sector.FOCUS, Sector.CLEAR_FOCUS, Sector.FOLLOW, Sector.GUARD,
                Sector.GUIDE, Sector.STAY, Sector.DEPLOY, Sector.REGROUP};
        assertEquals(order.length, Sector.values().length);
        for (int i = 0; i < order.length; i++) {
            assertEquals(order[i], Sector.values()[i]);
            assertEquals(i * 40.0F, order[i].dialAngle());
        }
        assertEquals(Sector.FOLLOW, Sector.forTask(CompanionTasks.IDLE_ID));
        assertEquals(Sector.GUARD, Sector.forTask(CompanionTasks.GUARD_ID));
        assertEquals(Sector.GUIDE, Sector.forTask(CompanionTasks.GUIDE_ID));
        assertEquals(Sector.STAY, Sector.forTask(CompanionTasks.STAY_ID));
    }

    @Test
    void needleTakesShortestPathAcrossDialWrapAndLidClosesOnCancel() {
        var motion = new PocketWatchMotion(Sector.REGROUP.dialAngle());
        var selection = new Decision(Phase.SELECTING, Sector.TOGGLE.dialAngle());
        motion.tick(selection);
        var between = motion.sample(0.5F);
        assertTrue(Mth.wrapDegrees(between.needle()) > -40.0F);
        assertTrue(between.lid() > 0 && between.lid() < motion.sample(1).lid());
        for (int i = 0; i < 18; i++) motion.tick(selection);
        assertEquals(0, Mth.wrapDegrees(motion.sample(1).needle()), 0.001F);
        assertTrue(motion.sample(1).lid() > 145);
        motion.tick(new Decision(Phase.CANCELLED, 0));
        assertTrue(motion.sample(1).lid() < 90);
        assertEquals(Signal.IDLE, motion.sample(1).signal());
    }

    @Test
    void validPreviewIsNotAcceptanceAndWaitingKeepsItsOwnSignal() {
        var motion = new PocketWatchMotion(Sector.FOLLOW.dialAngle());
        float deploy = Sector.DEPLOY.dialAngle();
        motion.tick(new Decision(Phase.BLOCKED, deploy));
        assertEquals(Signal.REJECT, motion.sample(1).signal());
        motion.tick(new Decision(Phase.READY, deploy));
        assertEquals(Signal.READY, motion.sample(1).signal());
        motion.tick(new Decision(Phase.PENDING, deploy));
        assertEquals(Signal.PENDING, motion.sample(1).signal());
    }

    @Test
    void replyIsMatchedOnceAndClearingDoesNotRecycleTheId() {
        var feedback = new PocketWatchMotion.Feedback();
        long old = feedback.begin(Sector.FOCUS.dialAngle());
        feedback.clear(); // Changed held stack, hand, world, or started a new gesture.
        long latest = feedback.begin(Sector.DEPLOY.dialAngle());
        assertFalse(feedback.resolve(old, true));
        assertEquals(Phase.PENDING, feedback.decision().phase());
        assertTrue(feedback.resolve(latest, false));
        assertEquals(new Decision(Phase.REJECTED, Sector.DEPLOY.dialAngle()), feedback.decision());
        assertFalse(feedback.resolve(latest, true));
        assertTrue(feedback.resolve(feedback.begin(Sector.DEPLOY.dialAngle()), true));
        assertEquals(Phase.ACCEPTED, feedback.decision().phase());
    }

    @Test
    void cancelAndTimeoutDoNotApplyLateRepliesOrPlaySuccess() {
        var feedback = new PocketWatchMotion.Feedback();
        float deploy = Sector.DEPLOY.dialAngle();
        long timedOut = feedback.begin(deploy);
        for (int i = 0; i < PocketWatchMotion.REPLY_TICKS; i++) feedback.tick();
        assertNull(feedback.decision());
        assertFalse(feedback.resolve(timedOut, true));
        long cancelled = feedback.begin(deploy);
        feedback.finish(deploy, Phase.CANCELLED);
        assertFalse(feedback.resolve(cancelled, true));
        assertEquals(Phase.CANCELLED, feedback.decision().phase());
    }
}
