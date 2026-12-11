package dev.twilightwonderland.client.item;

import dev.twilightwonderland.combat.revolver.Cartridge;
import dev.twilightwonderland.combat.revolver.RevolverTiming;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RevolverReloadMotionTest {
    private static final float EPSILON = 0.0001F;

    @Test
    void seatSyncDoesNotMoveTheActiveTargetOrDrawItTwice() {
        int duration = RevolverTiming.reloadDuration(4);
        int first = 4;
        int seatTick = RevolverTiming.insertionSeatTick(0);
        int target = RevolverReloadMotion.workingSlot(0, first, 2, 0);
        assertEquals(0, target);
        assertEquals(target, RevolverReloadMotion.workingSlot(0, first, 3, 1));
        assertEquals(1, RevolverReloadMotion.workingSlot(1, first, 2, 0));
        assertEquals(1, RevolverReloadMotion.workingSlot(1, first, 3, 1));
        for (int committed = 0; committed <= 1; committed++) {
            var before = RevolverReloadMotion.keyframe(seatTick - 0.01F, duration, first, 2 + committed, committed, -1.0F);
            assertEquals(target, before.carriedSlot());
            assertTrue(before.seated(5));
            assertFalse(before.seated(target));
            var seated = RevolverReloadMotion.keyframe(seatTick, duration, first, 2 + committed, committed, -1.0F);
            assertEquals(-1, seated.carriedSlot());
            assertTrue(seated.seated(target));
            assertEquals(1.0F, before.support().contact(), EPSILON);
            assertEquals(1.0F, seated.support().contact(), EPSILON);
            assertEquals(RevolverReloadMotion.socket(target, first), seated.support().point());
            assertPoint(before.support().point(), seated.support().point());
        }
        assertEquals(-1, RevolverReloadMotion.workingSlot(-1, first, 2, 0));
    }

    @Test
    void mixedRoundsStaySeatedThroughClosingAndIndexReset() {
        int first = 4;
        int duration = RevolverTiming.reloadDuration(1);
        int target = RevolverReloadMotion.workingSlot(0, first, 2, 0);
        int seat = RevolverTiming.insertionSeatTick(0);
        var held = RevolverReloadMotion.keyframe(seat - 0.01F, duration, first, 3, 1, -1.0F);
        assertEquals(target, held.carriedSlot());
        assertNull(held.seatedType(target, Cartridge.SCATTER, Cartridge.SCATTER));
        for (float t = seat; t <= duration; t += 0.25F) {
            var f = RevolverReloadMotion.keyframe(t, duration, first, 3, 1, -1.0F);
            assertEquals(-1, f.carriedSlot());
            assertEquals(Cartridge.BLANK, f.seatedType(4, Cartridge.BLANK, Cartridge.SCATTER));
            assertEquals(Cartridge.TRACER, f.seatedType(5, Cartridge.TRACER, Cartridge.SCATTER));
            assertEquals(Cartridge.SCATTER, f.seatedType(target, null, Cartridge.SCATTER));
            assertNull(f.seatedType(1, null, Cartridge.SCATTER));
        }
        var idle = RevolverReloadMotion.idle(0, 3, -1.0F);
        Cartridge[] rounds = {Cartridge.BLANK, Cartridge.TRACER, Cartridge.SCATTER};
        for (int i = 0; i < rounds.length; i++) {
            assertEquals(rounds[i], idle.seatedType(i, rounds[i], Cartridge.STANDARD));
            assertEquals(RevolverReloadMotion.socket((first + i) % 6, first), RevolverReloadMotion.socket(i, idle.first()));
        }
        assertNull(idle.seatedType(3, null, Cartridge.STANDARD));
        assertNull(idle.seatedType(2, null, Cartridge.STANDARD));
    }

    @Test
    void everyWellUsesAnAxialStrokeAndHandsOffAtLoopBoundaries() {
        for (int index = 0; index < 6; index++) {
            var slot = RevolverReloadMotion.slot(index);
            var approach = RevolverReloadMotion.gesture(slot, 0.47F);
            assertEquals(1.0F, approach.contact(), EPSILON);
            assertTrue(approach.point().x() < slot.x());
            assertEquals(slot.y(), approach.point().y(), EPSILON);
            assertEquals(slot.z(), approach.point().z(), EPSILON);
            var seated = RevolverReloadMotion.gesture(slot, RevolverTiming.INSERTION_SEAT_PROGRESS);
            assertEquals(slot, seated.point());
            assertEquals(1.0F, seated.contact(), EPSILON);
            var start = RevolverReloadMotion.gesture(slot, 0.0F);
            var end = RevolverReloadMotion.gesture(slot, 1.0F);
            assertEquals(0.0F, start.contact(), EPSILON);
            assertEquals(0.0F, end.contact(), EPSILON);
            assertEquals(1.0F, start.presence(), EPSILON);
            assertEquals(1.0F, end.presence(), EPSILON);
        }
    }

    @Test
    void openingLoopAndClosingJoinOnBothSidesWithoutBobbingTheGrip() {
        int duration = RevolverTiming.reloadDuration(6);
        int start = RevolverTiming.openingEndTick();
        int end = RevolverTiming.closingStartTick(duration);
        int stride = RevolverTiming.insertionSeatTick(1) - RevolverTiming.insertionSeatTick(0);
        assertEquals(end, start + 6 * stride);
        for (float side : new float[]{-1.0F, 1.0F}) {
            var work = RevolverReloadMotion.keyframe(start, duration, 0, 0, 0, side).pose();
            for (int boundary = 0; boundary <= 6; boundary++) {
                int tick = start + boundary * stride;
                var before = RevolverReloadMotion.keyframe(tick - 0.001F, duration, 0, 0, 0, side);
                var at = RevolverReloadMotion.keyframe(tick, duration, 0, 0, 0, side);
                var after = RevolverReloadMotion.keyframe(tick + 0.001F, duration, 0, 0, 0, side);
                assertMotion(before, at);
                assertMotion(at, after);
                assertEquals(before.seated(), after.seated());
                if (tick < end) {
                    var seat = RevolverReloadMotion.keyframe(tick + stride * RevolverTiming.INSERTION_SEAT_PROGRESS,
                            duration, 0, 0, 0, side).pose();
                    assertRoot(work, seat);
                    assertTrue(seat.grip() > work.grip());
                    assertTrue(seat.drum() < work.drum());
                }
            }
        }
    }

    @Test
    void interruptedReachAndImmediateRestartBlendFromWhatWasDrawn() {
        int duration = RevolverTiming.reloadDuration(4);
        float elapsed = RevolverTiming.insertionSeatTick(0) - 1.25F;
        var playback = new RevolverReloadMotion.Playback();
        var active = RevolverReloadMotion.keyframe(elapsed, duration, 4, 2, 0, -1.0F);
        var idle = RevolverReloadMotion.idle(4, 2, -1.0F);
        double start = 100.75;
        assertEquals(active, playback.sample(active, elapsed, start));
        var stopped = playback.sample(idle, -1.0F, start + 0.25);
        assertMotion(active, stopped);
        assertEquals(active.carriedSlot(), stopped.carriedSlot());
        var returning = playback.sample(idle, -1.0F, start + 1.5);
        assertTrue(returning.open() < active.open());
        assertTrue(returning.support().contact() < active.support().contact());
        assertPoint(active.support().point(), returning.support().point());
        assertEquals(active.carriedSlot(), returning.carriedSlot());
        var restarted = RevolverReloadMotion.keyframe(0.25F, duration, 4, 2, 0, -1.0F);
        assertMotion(returning, playback.sample(restarted, 0.25F, start + 2.0));
        var resumed = RevolverReloadMotion.keyframe(3.25F, duration, 4, 2, 0, -1.0F);
        assertEquals(resumed, playback.sample(resumed, 3.25F, start + 5.0));
    }

    @Test
    void rodPressHoldsAndReboundsWithThePalmLockedToTheTip() {
        int duration = RevolverTiming.reloadDuration(6);
        int intro = RevolverTiming.openingEndTick();
        for (float side : new float[]{-1.0F, 1.0F}) {
            var reach = RevolverReloadMotion.keyframe(intro * 0.52F, duration, 0, 0, 0, side);
            assertEquals(0.0F, reach.press(), EPSILON);
            assertTrue(reach.support().contact() > 0.0F && reach.support().contact() < 1.0F);
            for (float phase : new float[]{0.625F, 0.69F, 0.71F, 0.76F}) {
                var stroke = RevolverReloadMotion.keyframe(intro * phase, duration, 0, 0, 0, side);
                assertEquals(1.0F, stroke.open(), EPSILON);
                assertEquals(1.0F, stroke.support().contact(), EPSILON);
                assertEquals(1.0F, stroke.support().presence(), EPSILON);
                if (phase > 0.68F && phase < 0.72F) {
                    assertEquals(1.0F, stroke.press(), EPSILON);
                } else {
                    assertTrue(stroke.press() > 0.0F && stroke.press() < 1.0F);
                }
                assertRodTarget(stroke);
            }
            var retreat = RevolverReloadMotion.keyframe(intro * 0.85F, duration, 0, 0, 0, side);
            assertEquals(0.0F, retreat.press(), EPSILON);
            assertTrue(retreat.support().contact() > 0.0F && retreat.support().contact() < 1.0F);
            assertRodTarget(retreat);
        }
    }

    @Test
    void interruptedPressReboundsContinuouslyBeforeLettingGo() {
        float elapsed = RevolverTiming.openingEndTick() * 0.70F;
        int duration = RevolverTiming.reloadDuration(6);
        var playback = new RevolverReloadMotion.Playback();
        var pressed = RevolverReloadMotion.keyframe(elapsed, duration, 0, 0, 0, 1.0F);
        var idle = RevolverReloadMotion.idle(0, 0, 1.0F);
        assertEquals(pressed, playback.sample(pressed, elapsed, 80.0));
        assertMotion(pressed, playback.sample(idle, -1.0F, 81.0));
        var rebound = playback.sample(idle, -1.0F, 82.0);
        assertTrue(rebound.press() > 0.0F && rebound.press() < pressed.press());
        assertEquals(1.0F, rebound.support().contact(), EPSILON);
        assertEquals(pressed.open(), rebound.open(), EPSILON);
        assertRodTarget(rebound);
        var release = playback.sample(idle, -1.0F, 84.0);
        assertEquals(0.0F, release.press(), EPSILON);
        assertTrue(release.support().contact() < rebound.support().contact());
        assertEquals(idle, playback.sample(idle, -1.0F, 81.0 + RevolverReloadMotion.RETURN_TICKS));
    }

    @Test
    void closingCradlesBeforeTheHingeMovesAndLetsGoAfterItShuts() {
        int duration = RevolverTiming.reloadDuration(6);
        int start = RevolverTiming.closingStartTick(duration);
        float length = duration - start;
        float cradledAt = start + length * 0.245F;
        float foldingAt = start + length * 0.39F;
        float shutAt = start + length * 0.525F;
        var cradled = RevolverReloadMotion.keyframe(cradledAt, duration, 0, 6, 6, -1.0F);
        var folding = RevolverReloadMotion.keyframe(foldingAt, duration, 0, 6, 6, -1.0F);
        var shut = RevolverReloadMotion.keyframe(shutAt, duration, 0, 6, 6, -1.0F);
        assertEquals(1.0F, cradled.open(), EPSILON);
        assertEquals(RevolverTiming.cylinderOpen(foldingAt, duration), folding.open(), EPSILON);
        assertTrue(folding.open() > 0.0F && folding.open() < 1.0F);
        assertEquals(0.0F, shut.open(), EPSILON);
        for (var frame : new RevolverReloadMotion.Frame[]{cradled, folding, shut}) {
            assertEquals(1.0F, frame.support().contact(), EPSILON);
            assertPoint(cradled.support().point(), frame.support().point());
        }
        var released = RevolverReloadMotion.keyframe(start + length * 0.85F, duration, 0, 6, 6, -1.0F);
        assertEquals(0.0F, released.support().contact(), EPSILON);
        assertEquals(0.0F, released.support().presence(), EPSILON);
    }

    @Test
    void normalCompletionHasAlreadySettledAndDoesNotReplayTheReturn() {
        int duration = RevolverTiming.reloadDuration(1);
        var playback = new RevolverReloadMotion.Playback();
        var closing = RevolverReloadMotion.keyframe(duration - 0.4F, duration, 4, 5, 0, 1.0F);
        var idle = RevolverReloadMotion.idle(0, 6, 1.0F);
        assertMotion(idle, playback.sample(closing, duration - 0.4F, 50.6));
        assertFalse(playback.returning(51.0));
        assertEquals(idle, playback.sample(idle, -1.0F, 51.0));
    }

    @Test
    void referenceSilhouettesTurnDipAndHoldHighBeforeDroppingToWork() {
        int duration = RevolverTiming.reloadDuration(6);
        int intro = RevolverTiming.openingEndTick();
        var lift = RevolverReloadMotion.keyframe(intro * 0.09F, duration, 0, 0, 0, -1.0F);
        var turn = RevolverReloadMotion.keyframe(intro * 0.19F, duration, 0, 0, 0, -1.0F);
        var dip = RevolverReloadMotion.keyframe(intro * 0.34F, duration, 0, 0, 0, -1.0F);
        var high = RevolverReloadMotion.keyframe(intro * 0.58F, duration, 0, 0, 0, -1.0F);
        var hold = RevolverReloadMotion.keyframe(intro * 0.72F, duration, 0, 0, 0, -1.0F);
        var work = RevolverReloadMotion.keyframe(intro, duration, 0, 0, 0, -1.0F);
        assertTrue(turn.pose().x() > lift.pose().x() && turn.pose().yaw() < lift.pose().yaw());
        assertEquals(0.0F, turn.support().presence(), EPSILON);
        assertTrue(dip.pose().y() < 0.0F && dip.pose().pitch() < lift.pose().pitch());
        assertTrue(Math.abs(turn.pose().grip() - dip.pose().grip()) > 20.0F);
        assertTrue(high.pose().y() > work.pose().y());
        assertTrue(high.pose().pitch() > work.pose().pitch() + 30.0F);
        assertTrue(hold.pose().pitch() > work.pose().pitch() + 30.0F);
        assertEquals(1.0F, high.support().presence(), EPSILON);
        assertEquals(1.0F, work.support().presence(), EPSILON);
        assertEquals(0.0F, work.support().contact(), EPSILON);
        assertEquals(high, RevolverReloadMotion.keyframe(intro * 0.58F, duration, 0, 0, 0, 1.0F));
    }

    private static void assertMotion(RevolverReloadMotion.Frame expected, RevolverReloadMotion.Frame actual) {
        assertRoot(expected.pose(), actual.pose());
        assertEquals(expected.pose().grip(), actual.pose().grip(), EPSILON);
        assertEquals(expected.pose().drum(), actual.pose().drum(), EPSILON);
        assertEquals(expected.open(), actual.open(), EPSILON);
        assertEquals(expected.press(), actual.press(), EPSILON);
        var a = expected.support();
        var b = actual.support();
        assertEquals(a.tilt(), b.tilt(), EPSILON);
        assertEquals(a.presence(), b.presence(), EPSILON);
        assertEquals(a.wristRoll(), b.wristRoll(), EPSILON);
        assertEquals(a.contact(), b.contact(), EPSILON);
        if (a.contact() > EPSILON && b.contact() > EPSILON) assertPoint(a.point(), b.point());
    }

    private static void assertRoot(RevolverReloadMotion.Pose expected, RevolverReloadMotion.Pose actual) {
        assertEquals(expected.x(), actual.x(), EPSILON);
        assertEquals(expected.y(), actual.y(), EPSILON);
        assertEquals(expected.z(), actual.z(), EPSILON);
        assertEquals(expected.pitch(), actual.pitch(), EPSILON);
        assertEquals(expected.yaw(), actual.yaw(), EPSILON);
        assertEquals(expected.roll(), actual.roll(), EPSILON);
    }

    private static void assertRodTarget(RevolverReloadMotion.Frame frame) {
        assertPoint(new RevolverReloadMotion.Point((13.0F - 8.0F - frame.press() * 2.55F) / 16.0F,
                RevolverReloadMotion.DRUM_Y, 0.0F), frame.support().point());
    }

    private static void assertPoint(RevolverReloadMotion.Point expected, RevolverReloadMotion.Point actual) {
        assertEquals(expected.x(), actual.x(), EPSILON);
        assertEquals(expected.y(), actual.y(), EPSILON);
        assertEquals(expected.z(), actual.z(), EPSILON);
    }
}
