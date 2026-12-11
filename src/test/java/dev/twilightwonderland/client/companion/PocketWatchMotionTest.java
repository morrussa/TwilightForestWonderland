package dev.twilightwonderland.client.companion;

import dev.twilightwonderland.client.companion.PocketWatchCommandWheel.Sector;
import dev.twilightwonderland.client.companion.PocketWatchMotion.AudioCue;
import dev.twilightwonderland.client.companion.PocketWatchMotion.Decision;
import dev.twilightwonderland.client.companion.PocketWatchMotion.Phase;
import dev.twilightwonderland.client.companion.PocketWatchMotion.Signal;
import dev.twilightwonderland.client.companion.PocketWatchMotion.SoundKind;
import dev.twilightwonderland.companion.CompanionTasks;
import net.minecraft.util.Mth;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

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
        float peakLid = 0.0F;
        for (int i = 0; i < 18; i++) {
            motion.tick(selection);
            peakLid = Math.max(peakLid, motion.sample(1).lid());
        }
        // Spring-loaded brass lid overshoots slightly before settling near 148 degrees.
        assertTrue(peakLid > 148.0F, "Expected lid spring overshoot, got peak=" + peakLid);
        assertEquals(0, Mth.wrapDegrees(motion.sample(1).needle()), 0.05F);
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
        assertEquals(Phase.REJECTED, feedback.decision().phase());
        assertEquals(Sector.DEPLOY.dialAngle(), feedback.decision().angle());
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

    @Test
    void audioCuesAndRepeatedRejectionEventIdsTriggerCleanly() {
        var motion = new PocketWatchMotion(Sector.FOLLOW.dialAngle());
        List<SoundKind> sounds = new ArrayList<>();

        // Opening the watch emits OPEN once (no stray TICK on same resting angle).
        motion.tick(new Decision(Phase.SELECTING, Sector.FOLLOW.dialAngle(), false, 1L));
        motion.drainCues().stream().map(AudioCue::kind).forEach(sounds::add);
        assertEquals(List.of(SoundKind.OPEN), sounds);
        sounds.clear();

        // Scrolling to GUARD emits a mechanical TICK.
        motion.tick(new Decision(Phase.SELECTING, Sector.GUARD.dialAngle(), false, 2L));
        motion.drainCues().stream().map(AudioCue::kind).forEach(sounds::add);
        assertEquals(List.of(SoundKind.TICK), sounds);
        sounds.clear();

        // Transitioning into READY (Deploy/Focus lock) emits LOCK and enables emissive jewel glow.
        motion.tick(new Decision(Phase.READY, Sector.DEPLOY.dialAngle(), true, 3L));
        motion.drainCues().stream().map(AudioCue::kind).forEach(sounds::add);
        assertTrue(sounds.contains(SoundKind.LOCK));
        assertTrue(motion.sample(1).glow() > 0.2F);
        assertTrue(motion.sample(1).project() > 0.1F);
        sounds.clear();

        // Consecutive REJECTED events with distinct eventIds both emit REJECT and lateral roll shake.
        motion.tick(new Decision(Phase.REJECTED, Sector.DEPLOY.dialAngle(), false, 4L));
        assertTrue(motion.drainCues().stream().anyMatch(c -> c.kind() == SoundKind.REJECT));
        for (int i = 0; i < 6; i++) {
            motion.tick(new Decision(Phase.REJECTED, Sector.DEPLOY.dialAngle(), false, 4L));
            motion.drainCues();
        }
        motion.tick(new Decision(Phase.REJECTED, Sector.DEPLOY.dialAngle(), false, 5L));
        assertTrue(motion.drainCues().stream().anyMatch(c -> c.kind() == SoundKind.REJECT));
        assertTrue(Math.abs(motion.sample(1).rollKick()) > 2.0F);

        // Closing emits CLOSE exactly once as the lid latches shut.
        int closeCount = 0;
        for (int i = 0; i < 10; i++) {
            motion.tick(new Decision(Phase.REST, Sector.FOLLOW.dialAngle()));
            for (AudioCue cue : motion.drainCues()) {
                if (cue.kind() == SoundKind.CLOSE) closeCount++;
            }
        }
        assertEquals(1, closeCount);
        assertEquals(0.0F, motion.sample(1).lid(), 0.001F);
    }

    @Test
    void lockedRattleStaysClosedAndAcceptedBeginsClosingBeforeTimeout() {
        var motion = new PocketWatchMotion(Sector.TOGGLE.dialAngle());
        motion.tick(new Decision(Phase.LOCKED, Sector.TOGGLE.dialAngle(), false, 1L));
        assertTrue(motion.drainCues().stream().anyMatch(c -> c.kind() == SoundKind.REJECT));
        float maxLid = motion.sample(1).lid();
        for (int i = 0; i < 10; i++) {
            motion.tick(new Decision(Phase.LOCKED, Sector.TOGGLE.dialAngle(), false, 1L));
            maxLid = Math.max(maxLid, motion.sample(1).lid());
        }
        assertTrue(maxLid > 1.0F && maxLid < 20.0F, "Locked watch should rattle slightly without opening: " + maxLid);
        assertEquals(0.0F, motion.sample(1).lid(), 0.01F);

        // Open and accept: lid should begin snapping shut after the brief confirmation hold.
        for (int i = 0; i < 8; i++) motion.tick(new Decision(Phase.SELECTING, Sector.GUARD.dialAngle(), false, 2L));
        for (int i = 0; i < 12; i++) motion.tick(new Decision(Phase.ACCEPTED, Sector.GUARD.dialAngle(), false, 3L));
        assertTrue(motion.sample(1).lid() < 20.0F, "Accepted watch should start closing instead of freezing open");
    }

    @Test
    void timeStopSpinOpensLidAndSpinsNeedleWildly() {
        var motion = new PocketWatchMotion(0.0F);
        float totalTurn = 0.0F;
        float prevNeedle = motion.sample(1).needle();
        int ticksEmitted = 0;
        for (int i = 0; i < 12; i++) {
            motion.tick(new Decision(Phase.TIME_STOP_SPIN, 0.0F, true, 0L));
            float now = motion.sample(1).needle();
            float delta = now - prevNeedle;
            if (delta < 0.0F) delta += 360.0F;
            totalTurn += delta;
            prevNeedle = now;
            for (AudioCue cue : motion.drainCues()) {
                if (cue.kind() == SoundKind.TICK) ticksEmitted++;
            }
        }
        var pose = motion.sample(1);
        assertTrue(pose.lid() > 120.0F, "Time stop spin should hold the watch lid wide open");
        assertTrue(pose.glow() > 0.7F, "Time stop spin should illuminate the jewel");
        assertTrue(totalTurn > 480.0F, "Needle should spin wildly during spherical time stop, turned: " + totalTurn);
        assertTrue(ticksEmitted >= 3, "Wild spinning should emit frantic escapement ticks");
    }
}
