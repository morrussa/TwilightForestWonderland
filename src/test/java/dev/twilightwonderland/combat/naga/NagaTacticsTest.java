package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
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
    @Test void closingThreatsDelayRoarsAndOnlyCompletedWindowsCanRecoverFaster() {
        assertTrue(NagaTactics.safeToRoar(24, 24, 2, false, true));
        assertFalse(NagaTactics.safeToRoar(24, 15, 2, false, true));
        assertFalse(NagaTactics.safeToRoar(18, 18, 3, true, true));
        assertTrue(NagaTactics.safeToRoar(10, 10, 1.5, false, false));
        assertFalse(NagaTactics.canHurry(NagaAction.BITE, 39, true));
        assertFalse(NagaTactics.canHurry(NagaAction.DOUBLE_BITE, 59, true));
        assertFalse(NagaTactics.canHurry(NagaAction.STAGGER, 65, true));
        assertFalse(NagaTactics.canHurry(NagaAction.ROAR, 35, true));
        assertTrue(NagaTactics.canHurry(NagaAction.DOUBLE_BITE, 83, true));
        assertFalse(NagaTactics.canHurry(NagaAction.DOUBLE_BITE, 83, false));
    }
    @Test void closingOrCrossingThreatIsNotAChargeLane() {
        Vec3 straight = new Vec3(0, 0, 1), crossing = new Vec3(4, 0, 0), closing = new Vec3(0, 0, -6);
        assertTrue(NagaTactics.chargeLane(Vec3.ZERO, Vec3.ZERO, straight, 18, 1.5, true));
        assertFalse(NagaTactics.chargeLane(Vec3.ZERO, crossing, straight, 18, 1.5, true));
        assertFalse(NagaTactics.chargeLane(closing, closing, straight, 18, 4, true));
    }
    @Test void exitRiskAccountsForWidthAndTheEnemyCrossingBeforeReveal() {
        var box = new AABB(-2, 0, -2, 2, 4, 2);
        assertEquals(0, NagaTactics.exitRisk(new Vec3(12, 2, 0), box, Vec3.ZERO, 9));
        assertEquals(9, NagaTactics.exitRisk(new Vec3(12, 2, 0), box, new Vec3(24, 0, 0), 9));
        assertEquals(0, NagaTactics.exitRisk(new Vec3(12, 20, 0), box, new Vec3(24, 0, 0), 9));
    }
    @Test void rebuffMemoryAppliesToTheFailedMoveAndExpires() {
        var tactics = new NagaTactics();
        tactics.rebuff(NagaAction.BITE, NagaAction.BITE.duration - 1);
        assertTrue(tactics.rebuffed(NagaAction.BITE));
        assertFalse(tactics.rebuffed(NagaAction.DOUBLE_BITE));
        for (int i = 0; i < 37; i++) tactics.tick();
        assertFalse(tactics.rebuffed());
    }
    @Test void sourceRecoveryNeedsNoExtraIdleUnlessTheMoveWasCountered() {
        var tactics = new NagaTactics();
        assertEquals(6, tactics.recovery(NagaAction.BITE, true));
        for (var action : new NagaAction[]{NagaAction.BITE, NagaAction.CHARGE, NagaAction.ROAR, NagaAction.RESONATE})
            assertEquals(0, tactics.recovery(action, false));
    }
}
