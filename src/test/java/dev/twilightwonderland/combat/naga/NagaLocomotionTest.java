package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NagaLocomotionTest {
    private static List<NagaCombat.PartPose> straight(Vec3 root) {
        List<NagaCombat.PartPose> body = new ArrayList<>();
        for (int i = 0; i <= 12; i++)
            body.add(new NagaCombat.PartPose(root.add(0, Math.max(2.6, 6 - i * 1.8), -4 * i), 0, 0));
        return body;
    }

    @Test void turnsPropagateAlongDistanceInsteadOfRotatingTheWholeBody() {
        NagaLocomotion motion = new NagaLocomotion();
        var body = straight(Vec3.ZERO);
        motion.reset(Vec3.ZERO, body, false);
        for (int tick = 1; tick <= 80; tick++) {
            Vec3 root = tick <= 40 ? new Vec3(0, 0, tick * .3) : new Vec3((tick - 40) * .3, 0, 12);
            body = motion.desired(root, straight(root), body);
        }
        assertTrue(body.get(0).center().x > 11);
        assertTrue(Math.abs(body.get(9).center().x) < 2, "The tail still follows the old approach corridor");
        assertTrue(body.get(9).center().z < 1, "Distant sections must not be dragged sideways with the root");
    }

    @Test void stoppedSnakeDoesNotKeepAdvancingTheWave() {
        NagaLocomotion motion = new NagaLocomotion();
        var body = straight(Vec3.ZERO);
        motion.reset(Vec3.ZERO, body, false);
        for (int tick = 1; tick <= 60; tick++)
            body = motion.desired(new Vec3(0, 0, tick * .25), straight(new Vec3(0, 0, tick * .25)), body);
        var stopped = motion.desired(new Vec3(0, 0, 15), straight(new Vec3(0, 0, 15)), body);
        for (int tick = 0; tick < 100; tick++)
            assertEquals(stopped, motion.desired(new Vec3(0, 0, 15), straight(new Vec3(0, 0, 15)), stopped));
    }

    @Test void restingAfterAnAttackPreservesItsActualBodyPlacement() {
        NagaLocomotion motion = new NagaLocomotion();
        var body = straight(Vec3.ZERO);
        motion.reset(Vec3.ZERO, body, true);
        assertEquals(body, motion.desired(Vec3.ZERO, NagaMotions.worldPoses(NagaAction.IDLE, .3, 12, Vec3.ZERO, 90), body));
    }
}
