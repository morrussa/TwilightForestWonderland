package dev.twilightwonderland.client.firstperson;

import java.util.Objects;

/** Cues follow actual item-use ticks, never render frequency or a second independent clock. */
public final class UseTimeline<K> {
    private K key;
    private int previous = -1;
    private int current = -1;

    public void advance(K sessionKey, int elapsedTicks) {
        if (sessionKey == null) {
            reset();
            return;
        }
        int elapsed = Math.max(0, elapsedTicks);
        // Starting observation halfway through a use must not replay all its old sounds.
        previous = !Objects.equals(key, sessionKey) || elapsed < current ? elapsed - 1 : current;
        current = elapsed;
        key = sessionKey;
    }

    public boolean crossed(int markerTick) {
        return key != null && previous < markerTick && current >= markerTick;
    }

    public void reset() {
        key = null;
        previous = current = -1;
    }
}
