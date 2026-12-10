package dev.twilightwonderland.combat.revolver;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RevolverTimingTest {
    @Test
    void firstSteadyShotIsCenteredAndFollowUpSettles() {
        assertEquals(0.0F, RevolverTiming.spreadDegrees(true, false, Float.POSITIVE_INFINITY));
        float peak = RevolverTiming.spreadDegrees(true, false, 0.0F);
        float nextLegalShot = RevolverTiming.spreadDegrees(true, false, 14.0F);
        assertTrue(peak > nextLegalShot && nextLegalShot > 0.0F);
        assertEquals(0.0F, RevolverTiming.spreadDegrees(true, false, RevolverTiming.SETTLE_TICKS));
    }

    @Test
    void unstableSpreadIsLimitedAndSamplesDoNotLeaveItsCone() {
        assertTrue(RevolverTiming.spreadDegrees(false, false, Float.POSITIVE_INFINITY)
                > RevolverTiming.spreadDegrees(true, true, Float.POSITIVE_INFINITY));
        assertEquals(RevolverTiming.MAX_SPREAD_DEGREES, RevolverTiming.spreadDegrees(false, true, 0.0F));
        Vec3 forward = new Vec3(0, 0, 1);
        assertSame(forward, RevolverTiming.sampleDirection(forward, 0.0F, 0.99D, 0.2D));
        float max = RevolverTiming.MAX_SPREAD_DEGREES;
        for (Vec3 axis : new Vec3[]{forward, new Vec3(0, 1, 0), new Vec3(0.3, -0.4, 1).normalize()}) {
            for (int i = 0; i < 16; i++) {
                Vec3 direction = RevolverTiming.sampleDirection(axis, max, i / 15.0D, i / 16.0D);
                assertEquals(1.0D, direction.length(), 1.0E-9D);
                assertTrue(direction.dot(axis) >= Math.cos(Math.toRadians(max)) - 1.0E-9D);
            }
        }
    }

    @Test
    void reloadDurationAndInsertionWindowsScaleWithPlannedRounds() {
        assertEquals(22, RevolverTiming.openingEndTick());
        assertEquals(41, RevolverTiming.reloadDuration(1));
        assertEquals(48, RevolverTiming.reloadDuration(2));
        assertEquals(76, RevolverTiming.reloadDuration(6));
        for (int rounds = 0; rounds <= 6; rounds++) {
            int duration = RevolverTiming.reloadDuration(rounds);
            assertEquals(22 + rounds * 7 + 12, duration);
            assertEquals(rounds, RevolverTiming.insertionCount(duration));
            float beforeFirst = Math.nextDown(22.0F);
            assertEquals(-1, RevolverTiming.insertionIndex(beforeFirst, duration));
            assertEquals(-1.0F, RevolverTiming.insertionProgress(beforeFirst, duration));
            for (int index = 0; index < rounds; index++) {
                int start = 22 + index * 7;
                int seat = RevolverTiming.insertionSeatTick(index);
                float last = Math.nextDown((float) (start + 7));
                assertEquals(start + 5, seat);
                assertEquals(index, RevolverTiming.insertionIndex(start, duration));
                assertEquals(index, RevolverTiming.insertionIndex(last, duration));
                assertEquals(0.0F, RevolverTiming.insertionProgress(start, duration));
                assertEquals(5.0F / 7.0F, RevolverTiming.insertionProgress(seat, duration));
                assertEquals(RevolverTiming.INSERTION_SEAT_PROGRESS, RevolverTiming.insertionProgress(seat, duration));
                float progress = RevolverTiming.insertionProgress(last, duration);
                assertTrue(progress > 0.99F && progress < 1.0F);
            }
            assertEquals(duration - 12, RevolverTiming.closingStartTick(duration));
            assertEquals(-1, RevolverTiming.insertionIndex(duration - 12, duration));
            assertEquals(-1.0F, RevolverTiming.insertionProgress(duration - 12, duration));
        }
    }

    @Test
    void openingAndClosingProgressBracketTheWholeReloadPose() {
        for (int rounds : new int[]{1, 2, 6}) {
            int duration = RevolverTiming.reloadDuration(rounds);
            int openEnd = RevolverTiming.openingEndTick();
            int closeStart = RevolverTiming.closingStartTick(duration);
            assertEquals(0.0F, RevolverTiming.openingProgress(-1.0F));
            assertEquals(0.5F, RevolverTiming.openingProgress(openEnd * 0.5F));
            assertEquals(1.0F, RevolverTiming.openingProgress(openEnd));
            assertEquals(1.0F, RevolverTiming.openingProgress(closeStart));
            assertEquals(0.0F, RevolverTiming.closingProgress(closeStart - 1.0F, duration));
            assertEquals(0.0F, RevolverTiming.closingProgress(closeStart, duration));
            assertEquals(0.5F, RevolverTiming.closingProgress(closeStart + 6.0F, duration));
            assertEquals(1.0F, RevolverTiming.closingProgress(duration, duration));
            assertEquals(1.0F, RevolverTiming.closingProgress(duration + 1.0F, duration));
            assertEquals(0.0F, RevolverTiming.reloadPose(0, duration));
            assertTrue(RevolverTiming.reloadPose(openEnd - 1, duration) < 1.0F);
            assertEquals(1.0F, RevolverTiming.reloadPose(openEnd, duration));
            assertEquals(1.0F, RevolverTiming.reloadPose(closeStart, duration));
            assertTrue(RevolverTiming.reloadPose(closeStart + 1, duration) < 1.0F);
            assertEquals(0.0F, RevolverTiming.reloadPose(duration, duration));
            assertEquals(0.0F, RevolverTiming.reloadProgress(-1, duration));
            assertEquals(0.5F, RevolverTiming.reloadProgress(duration * 0.5F, duration));
            assertEquals(1.0F, RevolverTiming.reloadProgress(duration + 1, duration));
        }
    }

    @Test
    void cylinderSwingAndSoundsUseTheSameWindows() {
        for (int rounds : new int[]{1, 2, 6}) {
            int duration = RevolverTiming.reloadDuration(rounds);
            int openEnd = RevolverTiming.openingEndTick();
            int closeStart = RevolverTiming.closingStartTick(duration);
            assertEquals(0.0F, RevolverTiming.cylinderOpen(0, duration));
            assertEquals(0.0F, RevolverTiming.cylinderOpen(openEnd * 0.18F, duration), 0.0001F);
            assertEquals(0.5F, RevolverTiming.cylinderOpen(openEnd * 0.285F, duration), 0.0001F);
            assertEquals(1.0F, RevolverTiming.cylinderOpen(openEnd * 0.39F, duration), 0.0001F);
            for (int index = 0; index < rounds; index++) {
                assertEquals(1.0F, RevolverTiming.cylinderOpen(RevolverTiming.insertionSeatTick(index), duration));
            }
            assertEquals(1.0F, RevolverTiming.cylinderOpen(closeStart + 12 * 0.27F, duration), 0.0001F);
            assertEquals(0.5F, RevolverTiming.cylinderOpen(closeStart + 12 * 0.395F, duration), 0.0001F);
            assertEquals(0.0F, RevolverTiming.cylinderOpen(closeStart + 12 * 0.52F, duration), 0.0001F);
            assertEquals(0.0F, RevolverTiming.cylinderOpen(duration, duration));

            int opened = RevolverTiming.cylinderOpenedTick();
            int closed = RevolverTiming.cylinderClosedTick(duration);
            assertEquals(9, opened);
            assertEquals(closeStart + 7, closed);
            assertTrue(RevolverTiming.cylinderOpen(opened - 1, duration) < 1.0F);
            assertEquals(1.0F, RevolverTiming.cylinderOpen(opened, duration));
            assertTrue(RevolverTiming.cylinderOpen(closed - 1, duration) > 0.0F);
            assertEquals(0.0F, RevolverTiming.cylinderOpen(closed, duration));
        }
    }

    @Test
    void kickPeaksQuicklyAndReturnsThroughASmallCounterMotion() {
        assertEquals(1.0F, RevolverTiming.recoil(1.0F));
        assertTrue(RevolverTiming.recoil(0.0F) > 0.0F);
        assertTrue(RevolverTiming.recoil(5.0F) > 0.0F);
        assertTrue(RevolverTiming.recoil(8.0F) < 0.0F);
        assertEquals(0.0F, RevolverTiming.recoil(12.0F));
        assertTrue(RevolverTiming.muzzleFlash(0.5F) > 0.0F);
        assertEquals(0.0F, RevolverTiming.muzzleFlash(2.0F));
        assertEquals(0.0F, RevolverTiming.recoil(Float.POSITIVE_INFINITY));
    }
}
