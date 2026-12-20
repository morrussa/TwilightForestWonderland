package dev.twilightwonderland.lake;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WatchTrailTest {
    private final WatchTrail.Pool pool = new WatchTrail.Pool();
    private final WatchTrail trail = pool.acquire();

    private void record(int tick, double x) {
        trail.record(tick, new Vec3(x, 0, 0), null, tick, 0, 0, 0, false, 0);
    }

    @Test
    void skipsIdleEndsButKeepsMidairPausesAndReturnTrips() {
        double[] positions = {0, 0, 1, 2, 2, 3, 0, 0, 0};
        for (int i = 0; i < positions.length; i++) record(i, positions[i]);
        var path = trail.reverse(Vec3.ZERO);
        assertNotNull(path);
        assertEquals(5, path.yaw());
        for (double x : new double[]{3, 2, 2, 1, 0}) {
            assertEquals(x, path.position().x);
            path.advance();
        }
        assertEquals(0, path.remaining());
    }

    @Test
    void boundedToFiveSecondsEvenWithTwoWatches() {
        for (int i = 0; i <= 200; i++) {
            record(i, i);
            record(i, i + 1);
        }
        var path = trail.reverse(new Vec3(200, 0, 0));
        assertNotNull(path);
        assertEquals(100, path.remaining());
        for (int i = 199; i >= 100; i--) {
            assertEquals(i, path.position().x);
            assertEquals(i, path.yaw());
            path.advance();
        }
        assertEquals(0, path.remaining());
    }

    @Test
    void aGapTeleportOrIdleTargetCannotBeReplayed() {
        record(1, 0);
        record(2, 1);
        record(4, 2);
        assertNull(trail.reverse(new Vec3(2, 0, 0)));
        record(5, 3);
        assertNull(trail.reverse(new Vec3(40, 0, 0)));
        record(6, 40);
        record(7, 40.001);
        assertNull(trail.reverse(new Vec3(40, 0, 0)));
    }

    @Test
    void stationaryAnchorKeepsLatestPoseAndExpiresOnlyWhenWholeTripLeavesWindow() {
        for (int i = 0; i <= 500; i++) record(i, 0);
        assertTrue(trail.idle());
        assertNull(trail.reverse(Vec3.ZERO));
        for (int i = 501; i <= 600; i++) record(i, 1);
        var path = trail.reverse(new Vec3(1, 0, 0));
        assertNotNull(path);
        assertEquals(1, path.remaining());
        assertEquals(500, path.yaw());
        assertFalse(trail.idle());
        record(601, 1);
        assertTrue(trail.idle());
        assertNull(trail.reverse(new Vec3(1, 0, 0)));
    }

    @Test
    void replayKeepsExactPoseAndLastAppliedProjectileVelocityAfterWrap() {
        double far = 29_999_950.000_123;
        for (int i = 0; i <= 203; i++) {
            trail.record(i, new Vec3(far + i * 0.125, 44, -far), new Vec3(i * 0.003, -0.25, 0.3),
                    i, -i, 12, 42, i % 2 == 0, 1.75F);
        }
        var path = trail.reverse(new Vec3(far + 203 * 0.125, 44, -far));
        assertNotNull(path);
        assertEquals(new Vec3(far + 202 * 0.125, 44, -far), path.position());
        assertEquals(-202, path.pitch());
        assertEquals(12, path.head());
        assertEquals(42, path.body());
        assertTrue(path.grounded());
        assertEquals(1.75F, path.fallDistance());
        path.advance();
        assertFalse(path.grounded());
        assertEquals(new Vec3(-202 * 0.003, 0.25, -0.3), path.reversedLastVelocity());
        while (path.remaining() != 0) path.advance();
        assertEquals(new Vec3(-103 * 0.003, 0.25, -0.3), path.reversedLastVelocity());
    }

    @Test
    void lanesAreIndependentBoundedAndSafeToRecycleAfterPlayback() {
        var neighbor = pool.acquire();
        assertNotNull(neighbor);
        neighbor.record(0, Vec3.ZERO, null, 90, 0, 0, 0, true, 0);
        for (int i = 0; i <= 201; i++) record(i, i);
        var path = trail.reverse(new Vec3(201, 0, 0));
        assertNotNull(path);
        double[] snapshot = path.coordinates();
        assertEquals(300, snapshot.length);
        assertEquals(200, snapshot[0]);
        assertEquals(101, snapshot[297]);
        for (int i = 2; i < 256; i++) assertNotNull(pool.acquire());
        assertNull(pool.acquire());
        assertEquals(200, path.position().x);
        pool.release(trail);
        assertSame(trail, pool.acquire());
        assertFalse(trail.seen(201));
        assertNull(trail.reverse(new Vec3(201, 0, 0)));
        for (int i = 0; i <= 201; i++) record(i, -i);
        assertEquals(200, snapshot[0]);
        assertEquals(101, snapshot[297]);
        neighbor.record(1, new Vec3(1, 0, 0), null, 0, 0, 0, 0, false, 0);
        assertEquals(90, neighbor.reverse(new Vec3(1, 0, 0)).yaw());
    }

    @Test
    void trimmingOrAbortingTheFirstStepDoesNotConsumeHistory() {
        record(1, 0);
        record(2, 0.25);
        record(3, 0.5);
        var now = new Vec3(0.5, 0, 0);
        var abandoned = trail.reverse(now);
        assertNotNull(abandoned);
        abandoned.advance();
        assertArrayEquals(new double[]{0.25, 0, 0, 0, 0, 0}, trail.reverse(now).coordinates());
    }
}
