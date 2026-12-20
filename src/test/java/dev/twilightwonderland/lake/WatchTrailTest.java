package dev.twilightwonderland.lake;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WatchTrailTest {
    private final WatchTrail trail = new WatchTrail();

    private void record(int tick, double x) {
        trail.record(tick, new WatchTrail.Frame(new Vec3(x, 0, 0), Vec3.ZERO, tick, 0, 0, 0, false, 0));
    }

    @Test
    void skipsIdleEndsButKeepsMidairPausesAndReturnTrips() {
        double[] positions = {0, 0, 1, 2, 2, 3, 0, 0, 0};
        for (int i = 0; i < positions.length; i++) record(i, positions[i]);
        var path = trail.reverse(Vec3.ZERO);
        assertEquals(List.of(3.0, 2.0, 2.0, 1.0, 0.0), path.stream().map(frame -> frame.pos().x).toList());
        assertEquals(5, path.getFirst().yaw());
    }

    @Test
    void boundedToFiveSecondsEvenWithTwoWatches() {
        for (int i = 0; i <= 200; i++) {
            record(i, i);
            record(i, i + 1);
        }
        var path = trail.reverse(new Vec3(200, 0, 0));
        assertEquals(100, path.size());
        assertEquals(199, path.getFirst().pos().x);
        assertEquals(100, path.getLast().pos().x);
    }

    @Test
    void aGapTeleportOrIdleTargetCannotBeReplayed() {
        record(1, 0);
        record(2, 1);
        record(4, 2);
        assertTrue(trail.reverse(new Vec3(2, 0, 0)).isEmpty());
        record(5, 3);
        assertTrue(trail.reverse(new Vec3(40, 0, 0)).isEmpty());
        record(6, 40);
        record(7, 40.001);
        assertTrue(trail.reverse(new Vec3(40, 0, 0)).isEmpty());
    }
}
