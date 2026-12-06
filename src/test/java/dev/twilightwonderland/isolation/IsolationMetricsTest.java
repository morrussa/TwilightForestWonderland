package dev.twilightwonderland.isolation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IsolationMetricsTest {
    @Test void samplesAreBoundedAndOldStallsAgeOut() {
        var metrics = new IsolationMetrics();
        metrics.record("full_tick", 1_000_000_000);
        for (int i = 0; i < 512; i++) metrics.record("full_tick", 5_000_000);
        var summary = metrics.summary("full_tick");
        assertEquals(512, summary.samples());
        assertEquals(5, summary.meanMs());
        assertEquals(5, summary.p99Ms());
        assertEquals(5, summary.maxMs());
    }
    @Test void percentileIncludesRareStallsWithoutLosingStageSeparation() {
        var metrics = new IsolationMetrics();
        for (int i = 0; i < 98; i++) metrics.record("full_tick", 1_000_000);
        metrics.record("full_tick", 100_000_000);
        metrics.record("full_tick", 200_000_000);
        metrics.record("scene_tick", 3_000_000);
        assertEquals(1, metrics.summary("full_tick").p95Ms());
        assertEquals(100, metrics.summary("full_tick").p99Ms());
        assertEquals(3, metrics.summary("scene_tick").maxMs());
    }
}
