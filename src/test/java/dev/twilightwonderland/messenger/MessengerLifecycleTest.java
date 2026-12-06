package dev.twilightwonderland.messenger;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MessengerLifecycleTest {
    @Test void interruptedSpeechCannotTurnIntoAPayout() {
        var clock = new MessengerLifecycle(1200);
        assertFalse(clock.beginTalk(false));
        assertTrue(clock.beginTalk(true));
        for (int i = 0; i < 180; i++) clock.tick(true, true, true);
        clock.tick(true, false, true);
        assertEquals(MessengerLifecycle.Phase.WAITING, clock.phase());
        assertFalse(clock.gift());
        for (int i = 0; i < 300; i++) clock.tick(true, true, true);
        assertEquals(MessengerLifecycle.Phase.WAITING, clock.phase());
        assertTrue(clock.beginTalk(true));
        for (int i = 0; i < 100; i++) clock.tick(true, true, true);
        clock.tick(true, true, false);
        assertEquals(MessengerLifecycle.Phase.WAITING, clock.phase());
        assertFalse(clock.gift());
    }

    @Test void completeConversationHasFourLinesAndExactlyOneTerminalOutcome() {
        var clock = new MessengerLifecycle(1200);
        assertTrue(clock.beginTalk(true));
        List<Integer> lines = new ArrayList<>();
        lines.add(0);
        for (int i = 0; i < MessengerLifecycle.LINE_TICKS * MessengerLifecycle.LINE_COUNT; i++) {
            int line = clock.tick(true, true, true);
            if (line >= 0) lines.add(line);
        }
        assertEquals(List.of(0, 1, 2, 3), lines);
        assertEquals(MessengerLifecycle.Phase.LEAVING, clock.phase());
        assertTrue(clock.gift());
        assertFalse(clock.beginTalk(true));
        for (int i = 0; i < MessengerLifecycle.FADE_TICKS; i++) clock.tick(true, true, true);
        assertEquals(MessengerLifecycle.Phase.FINISHED, clock.phase());
        assertEquals(-1, clock.tick(true, true, true));
        assertFalse(clock.beginTalk(true));
        clock.leave(false);
        assertEquals(MessengerLifecycle.Phase.FINISHED, clock.phase());
    }

    @Test void timeoutAndMissingRecipientHaveNoRewardAndABoundedExit() {
        for (boolean available : new boolean[]{false, true}) {
            var clock = new MessengerLifecycle(20);
            clock.beginTalk(true);
            for (int i = 0; i < 20 + MessengerLifecycle.FADE_TICKS; i++)
                clock.tick(available, true, true);
            assertEquals(MessengerLifecycle.Phase.FINISHED, clock.phase());
            assertFalse(clock.gift());
        }
    }
}
