package dev.twilightwonderland.isolation;

import java.util.HashMap;
import java.util.Map;

/** Structural blockers sleep until explicitly invalidated; transient unload blockers back off. */
public final class ResetRetryPolicy {
    private record Retry(long epoch, long at, int failures, boolean structural) {}
    private final Map<Long, Retry> retries = new HashMap<>();
    public boolean ready(long area, long epoch, long now) {
        Retry retry = retries.get(area);
        return retry == null || retry.epoch != epoch || !retry.structural && now >= retry.at;
    }
    public void defer(long area, long epoch, long now, boolean structural) {
        Retry old = retries.get(area);
        int failures = old == null || old.epoch != epoch ? 1 : Math.min(5, old.failures + 1);
        retries.put(area, new Retry(epoch, now + Math.min(1200, 40L << failures), failures, structural));
    }
    public void invalidate(long area) { retries.remove(area); }
}
