package dev.twilightwonderland.client.firstperson;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UseTimelineTest {
    @Test
    void skippedTicksStillPlayCueOnce() {
        var clock = new UseTimeline<String>();
        clock.advance("syringe-main", 10);
        assertFalse(clock.crossed(12));
        clock.advance("syringe-main", 14);
        assertTrue(clock.crossed(12));
        clock.advance("syringe-main", 14);
        assertFalse(clock.crossed(12));
        clock.advance("syringe-main", 15);
        assertFalse(clock.crossed(12));
    }

    @Test
    void newHandOrStackDoesNotReplayOldCues() {
        var clock = new UseTimeline<String>();
        clock.advance("main", 8);
        clock.advance("offhand", 20);
        assertFalse(clock.crossed(10));
        assertFalse(clock.crossed(18));
        clock.advance("offhand", 10); // Same item, freshly restarted use.
        assertTrue(clock.crossed(10));
        assertFalse(clock.crossed(18));
    }

    @Test
    void cancelAndWorldResetDiscardPendingCues() {
        var clock = new UseTimeline<String>();
        clock.advance("tablets", 17);
        clock.advance("tablets", 18);
        assertTrue(clock.crossed(18));
        clock.advance(null, 0);
        assertFalse(clock.crossed(18));
        clock.advance("tablets", 0);
        assertFalse(clock.crossed(18));
        clock.advance("tablets", 18);
        clock.reset();
        assertFalse(clock.crossed(18));
    }
}
