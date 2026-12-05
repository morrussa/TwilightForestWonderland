package dev.twilightwonderland.combat.naga;

import org.junit.jupiter.api.Test;
import java.util.EnumSet;
import static org.junit.jupiter.api.Assertions.*;

class NagaTacticsTest {
    @Test void noLegalReachMeansNoAttackAndRecentMovesHaveRealCooldowns() {
        var tactics = new NagaTactics();
        assertEquals(NagaAction.IDLE, tactics.choose(EnumSet.noneOf(NagaAction.class), 4, false, false, .5));
        tactics.started(NagaAction.BITE);
        assertEquals(NagaAction.DOUBLE_BITE, tactics.choose(EnumSet.of(NagaAction.BITE, NagaAction.DOUBLE_BITE), 4, false, false, 0));
        for (int i = 0; i < NagaAction.BITE.duration + 42; i++) tactics.tick();
        assertTrue(tactics.ready(NagaAction.BITE));
    }
    @Test void repetitionsAreDiscouragedButTheOnlyLegalMoveRemainsAvailable() {
        var tactics = new NagaTactics();
        tactics.started(NagaAction.BITE);
        for (int i = 0; i < 200; i++) tactics.tick();
        int bites = 0, close = 0;
        for (int i = 0; i < 1000; i++) {
            var choice = tactics.choose(EnumSet.of(NagaAction.BITE, NagaAction.DOUBLE_BITE), 4, false, false, i / 1000.0);
            if (choice == NagaAction.BITE) bites++;
            if (choice == NagaAction.DOUBLE_BITE) close++;
        }
        assertTrue(close > bites * 5);
        assertEquals(NagaAction.BITE, tactics.choose(EnumSet.of(NagaAction.BITE), 4, false, false, .99));
    }
    @Test void shieldBreakAndExertionAlwaysOfferAPunishWindow() {
        var tactics = new NagaTactics();
        assertEquals(40, tactics.recovery(NagaAction.BITE, true, true));
        assertEquals(42, tactics.recovery(NagaAction.CHARGE, false, false));
        assertEquals(64, tactics.recovery(NagaAction.RESONATE, false, false));
        assertTrue(tactics.recovery(NagaAction.BITE, false, true) < tactics.recovery(NagaAction.BITE, false, false));
    }
}
