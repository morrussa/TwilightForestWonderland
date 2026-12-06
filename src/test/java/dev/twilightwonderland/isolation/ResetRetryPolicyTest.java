package dev.twilightwonderland.isolation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ResetRetryPolicyTest {
    @Test void unchangedSpanningStructuresNeverRescanOnATimer() {
        var retry = new ResetRetryPolicy();
        retry.defer(10, 2, 100, true);
        assertFalse(retry.ready(10, 2, Long.MAX_VALUE));
        assertTrue(retry.ready(11, 2, 100));
        assertTrue(retry.ready(10, 3, 100));
        retry.invalidate(10);
        assertTrue(retry.ready(10, 2, 100));
    }
    @Test void UnloadingRetriesBackOffButEventuallyResume() {
        var retry = new ResetRetryPolicy();
        retry.defer(1, 0, 0, false);
        assertFalse(retry.ready(1, 0, 40));
        assertTrue(retry.ready(1, 0, 80));
        retry.defer(1, 0, 80, false);
        assertFalse(retry.ready(1, 0, 160));
        assertTrue(retry.ready(1, 0, 240));
    }
}
