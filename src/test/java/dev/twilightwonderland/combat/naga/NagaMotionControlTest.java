package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class NagaMotionControlTest {
    @Test void steadyFlightPredictionReachesTheActualFutureTarget() {
        var target = new NagaAirPath.Target(new Vec3(0, 14, 18), new Vec3(.3, 0, 0), .5, true);
        var path = NagaAirPath.select(Vec3.ZERO, List.of(target), (x,z) -> 0, p -> true, 0).orElseThrow();
        boolean contact = false;
        for (int tick = 1; tick <= path.flightTicks(); tick++) {
            Vec3 future = target.center().add(target.velocity().scale(18 + tick));
            Vec3 before = path.at((tick-1.0)/path.flightTicks()).add(path.tangent((tick-1.0)/path.flightTicks()).scale(1.8));
            Vec3 after = path.at(tick/(double)path.flightTicks()).add(path.tangent(tick/(double)path.flightTicks()).scale(1.8));
            contact |= NagaAirPath.sweptMouth(before, after, new AABB(future, future).inflate(.3, .7, .3));
        }
        assertTrue(contact, "A constant lateral velocity must not be systematically under-led");
    }

    @Test void steeringKeepsTheFlownTrailAndLandingAndClosesBeforeContact() {
        var path = new NagaAirPath(Vec3.ZERO, new Vec3(0, 0, 32), 14, 0, 44);
        var target = new NagaAirPath.Target(path.at(.45).add(path.tangent(.45).scale(1.8)).add(3,0,0), Vec3.ZERO, .5, true);
        var steered = path.steer(.18, target);
        assertNotSame(path, steered);
        for (double t = -.5; t <= .18; t += .01) assertEquals(path.at(t), steered.at(t));
        assertEquals(path.at(1), steered.at(1));
        assertTrue(steered.at(.45).x > path.at(.45).x);
        assertSame(steered, steered.steer(.4, target), "Late dodges must remain effective");
        var before = path.body(.18, 12);
        var after = steered.body(.18, 12);
        for (int i = 0; i < before.size(); i++) {
            assertEquals(before.get(i).center(), after.get(i).center());
            assertEquals(before.get(i).yaw(), after.get(i).yaw(), .1);
            assertEquals(before.get(i).pitch(), after.get(i).pitch(), .1);
        }
    }

    @Test void crawlingUncoilsAndFollowsCornersWithoutStretchingOrResetting() {
        var stance = NagaRig.spawn(Vec3.ZERO, 0, 12, 1, (x,z) -> 0);
        var crawl = new NagaCrawl(stance, 0);
        var poses = stance;
        for (int tick = 0; tick < 180; tick++) {
            float yaw = tick < 100 ? 0 : Math.min(90, (tick - 100) * 2);
            var step = crawl.probe(yaw, .43, poses, (x,z) -> 0);
            assertNotNull(step);
            for (int part = 0; part < poses.size(); part++) {
                assertTrue(step.poses().get(part).center().distanceTo(poses.get(part).center()) < 1.3, "No entry/loop snap");
                if (part > 0) assertTrue(step.poses().get(part).center().distanceTo(step.poses().get(part-1).center()) < 4.5);
            }
            crawl.commit(step); poses = step.poses();
        }
        assertTrue(poses.get(0).center().distanceTo(stance.get(0).center()) > 45);
        assertTrue(poses.get(12).center().distanceTo(stance.get(12).center()) > 30, "The tail must follow, not keep recoiling");
    }
}
