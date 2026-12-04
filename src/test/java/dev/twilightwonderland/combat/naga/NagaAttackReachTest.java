package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NagaAttackReachTest {
    private static AABB player(double x, double y, double z) {
        return new AABB(x - .3, y, z - .3, x + .3, y + 1.8, z + .3);
    }

    @Test void biteUsesTheActiveHeadWindowInsteadOfARootDistanceThreshold() {
        assertTrue(NagaAttackReach.canReach(NagaAction.BITE, 12, Vec3.ZERO, 0, player(0, 0, 6)));
        assertFalse(NagaAttackReach.canReach(NagaAction.BITE, 12, Vec3.ZERO, 0, player(0, 0, 14)));
        assertFalse(NagaAttackReach.canReach(NagaAction.BITE, 12, Vec3.ZERO, 0, player(0, 20, 6)));
        assertFalse(NagaAttackReach.canReach(NagaAction.BITE, 12, Vec3.ZERO, 0, player(0, 0, -6)));
    }

    @Test void reachFollowsWorldHeadingAndRootPosition() {
        Vec3 root = new Vec3(91, 64, -37);
        assertTrue(NagaAttackReach.canReach(NagaAction.BITE, 12, root, -90, player(97, 64, -37)));
        assertFalse(NagaAttackReach.canReach(NagaAction.BITE, 12, root, 90, player(97, 64, -37)));
    }

    @Test void chargeIncludesFiniteTravelButCannotCoverTheWholeCourtyard() {
        assertTrue(NagaAttackReach.canReach(NagaAction.CHARGE, 12, Vec3.ZERO, 0, player(0, 0, 16)));
        assertFalse(NagaAttackReach.canReach(NagaAction.CHARGE, 12, Vec3.ZERO, 0, player(0, 0, 40)));
        assertFalse(NagaAttackReach.canReach(NagaAction.CHARGE, 12, Vec3.ZERO, 0, player(0, 24, 16)));
    }

    @Test void severedBodyCannotSelectATailAttack() {
        for (int count = 2; count <= 5; count++)
            assertFalse(NagaAttackReach.canReach(NagaAction.TAIL, count, Vec3.ZERO, 0, player(0, 0, 6)));
    }
}
