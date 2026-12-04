package dev.twilightwonderland.combat.naga;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NagaMotionTest {
    @Test void allActionsHaveFinitePosesAtEverySupportedBodyLength() {
        for (NagaAction action : NagaAction.values()) for (int count = 2; count <= 12; count++) {
            for (int i = 0; i <= action.duration; i++) {
                var pose = NagaMotions.sample(action, i / (double) action.duration, count);
                assertEquals(count + 1, pose.points().length);
                for (var point : pose.points()) {
                    assertTrue(Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z));
                }
                assertTrue(pose.direction().length() > 0.99);
            }
        }
    }
    @Test void biteActuallyExtendsTheHeadAndEndsWithRecovery() {
        var ready = NagaMotions.sample(NagaAction.BITE, 0, 12);
        var bite = NagaMotions.sample(NagaAction.BITE, 0.4, 12);
        var recover = NagaMotions.sample(NagaAction.BITE, 1, 12);
        assertTrue(bite.points()[0].z > ready.points()[0].z + 2);
        assertTrue(recover.points()[0].z < bite.points()[0].z - 1);
        assertFalse(NagaAction.BITE.active(NagaAction.BITE.duration - 1));
    }
    @Test void damageWindowsAreFiniteAndExcludeWindupAndRecovery() {
        for (NagaAction action : NagaAction.values()) {
            assertFalse(action.active(0));
            assertFalse(action.active(action.duration));
            if (action.activeStart >= 0) {
                assertTrue(action.active(action.activeStart));
                assertFalse(action.active(action.activeEnd));
                assertTrue(action.activeEnd < action.duration);
            }
        }
    }
    @Test void shortBodyDropsItsUnsupportedNeckToTheGround() {
        var pose = NagaMotions.sample(NagaAction.IDLE, 0.25, 3);
        assertTrue(pose.points()[0].y <= 1.6 * NagaDimensions.SCALE);
        assertTrue(pose.points()[3].y <= 0.98 * NagaDimensions.SCALE);
    }
}
