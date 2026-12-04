package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class NagaRigTest {
    private static List<NagaCombat.PartPose> rest(int count, float yaw) {
        var trail = new NagaTrail(); trail.reset(Vec3.ZERO, List.of(), yaw);
        return NagaRig.ground(Vec3.ZERO, yaw, count, trail, (x, z) -> 0);
    }
    @Test void everyFrameHasGroundSupportAndFixedAnatomy() {
        for (int count = 2; count <= 12; count++) for (var action : NagaAction.values()) {
            if ((action == NagaAction.TAIL || action == NagaAction.SCATTER) && count < 8) continue;
            var initial = rest(count, 27);
            var previous = initial;
            for (int tick = 0; tick <= action.duration; tick++) {
                var pose = NagaRig.action(initial, action, tick, 27, 1);
                String at = action + " count=" + count + " age=" + tick;
                for (int part = 0; part < pose.size(); part++) {
                    assertTrue(NagaDimensions.box(pose.get(part), part, false).boundsMin().y >= -.025,
                            at + " underground part=" + part + " bottom=" + NagaDimensions.box(pose.get(part), part, false).boundsMin().y);
                    if (part > 0) assertEquals(3, pose.get(part).center().distanceTo(pose.get(part - 1).center()), 1e-5, at);
                    assertTrue(previous.get(part).center().distanceTo(pose.get(part).center()) <= 2, at + " discontinuity");
                    if (part >= NagaRig.shoulder(count))
                        assertEquals(NagaDimensions.height(part), pose.get(part).center().y, 1e-8, at + " lost support");
                }
                previous = pose;
            }
        }
    }
    @Test void attacksRecoverToTheirOwnStance() {
        var initial = rest(12, 0);
        for (var action : NagaAction.values()) {
            var end = NagaRig.action(initial, action, action.duration, 30, 1);
            var shift = NagaRig.forward(30).scale(NagaRig.chargeDistance(action, action.duration));
            for (int i = 0; i < end.size(); i++) {
                assertEquals(0, initial.get(i).center().add(shift).distanceTo(end.get(i).center()), 1e-8);
                assertEquals(initial.get(i).yaw(), end.get(i).yaw());
            }
        }
    }
    @Test void bitePlantsRearAndActuallyReachesGroundTarget() {
        var initial = rest(12, 0);
        var strike = NagaRig.action(initial, NagaAction.BITE, 28, 0, 1);
        for (int i = 5; i < initial.size(); i++) assertEquals(initial.get(i).center(), strike.get(i).center());
        assertTrue(strike.get(0).center().z - initial.get(0).center().z > 3);
        assertTrue(strike.get(0).center().y < 2.2);
        assertTrue(NagaAction.BITE.active(28));
        assertFalse(NagaAction.BITE.active(10));
        assertTrue(NagaRig.jaw(NagaAction.BITE, 24) > NagaRig.jaw(NagaAction.BITE, 32));
    }
    @Test void unacceptedTravelDoesNotMoveHistory() {
        var trail = new NagaTrail(); trail.reset(Vec3.ZERO, List.of(), 0);
        Vec3 original = trail.behind(Vec3.ZERO, 10, 0);
        trail.behind(new Vec3(100, 0, 100), 10, 0);
        assertEquals(original, trail.behind(Vec3.ZERO, 10, 0));
        for (int i = 1; i <= 20; i++) trail.accept(new Vec3(0, 0, i * .3));
        assertEquals(2, trail.behind(new Vec3(0, 0, 6), 4, 0).z, 1e-8);
    }
    @Test void unsupportedGroundProducesNoFabricatedPose() {
        var trail = new NagaTrail(); trail.reset(Vec3.ZERO, List.of(), 0);
        assertTrue(NagaRig.ground(Vec3.ZERO, 0, 12, trail, (x, z) -> Double.NaN).isEmpty());
    }
    @Test void losingTheSupportingRearSettlesWithoutBreakingLinks() {
        var full = rest(12, 0);
        for (int count = 2; count <= 5; count++) {
            var remnant = List.copyOf(full.subList(0, count + 1));
            var previous = remnant;
            for (int tick = 1; tick <= 36; tick++) {
                var pose = NagaRig.settle(remnant, tick / 36.0, 0);
                for (int i = 0; i < pose.size(); i++) {
                    assertTrue(NagaDimensions.box(pose.get(i), i, false).boundsMin().y >= -.025);
                    assertTrue(previous.get(i).center().distanceTo(pose.get(i).center()) < 1);
                    if (i > 0) assertEquals(3, pose.get(i).center().distanceTo(pose.get(i - 1).center()), 1e-8);
                }
                previous = pose;
            }
            for (int i = NagaRig.shoulder(count); i <= count; i++)
                assertEquals(NagaDimensions.height(i), previous.get(i).center().y, 1e-8);
        }
    }
}
