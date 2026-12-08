package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NagaPoseHistoryTest {
    private static NagaPoseHistory.Sample sample(long tick, int sequence, NagaAction action, int age, double x) {
        return new NagaPoseHistory.Sample(tick, sequence, action, age,
                List.of(new NagaCombat.PartPose(new Vec3(x, 10, 0), 0, 0)), age, x / 10);
    }

    @Test
    void samplesOwnTheirPoseDataAndFirstFrameDoesNotBlendFromDefaults() {
        var history = new NagaPoseHistory();
        var poses = new ArrayList<>(sample(1, 1, NagaAction.BITE, 20, 4).poses());
        var first = new NagaPoseHistory.Sample(1, 1, NagaAction.BITE, 20, poses, 30, .7);
        history.receive(first, 10);
        poses.clear();
        assertEquals(1, history.poses(10, 0).size());
        assertEquals(30, history.jaw(10, 0));
        assertEquals(.7, history.fan(10, 0));
    }

    @Test
    void consecutiveSamplesInterpolateOnceAndNeverExtrapolate() {
        var history = new NagaPoseHistory();
        history.receive(sample(1, 1, NagaAction.BITE, 10, 0), 10);
        history.receive(sample(2, 1, NagaAction.BITE, 12, 2), 11);
        assertEquals(1, history.poses(11, .5F).get(0).center().x, 1e-6);
        assertEquals(11, history.age(11, .5F));
        assertEquals(11, history.jaw(11, .5F));
        assertEquals(.1, history.fan(11, .5F), 1e-6);
        assertEquals(2, history.poses(20, .5F).get(0).center().x, 1e-6);
        assertEquals(12, history.age(20, .5F));
        assertFalse(history.receive(sample(1, 1, NagaAction.BITE, 5, 9), 20));
        assertFalse(history.receive(sample(2, 1, NagaAction.BITE, 5, 9), 20));
        assertEquals(12, history.age(20, .5F), "Old or duplicate packets cannot rewind the clock");
    }

    @Test
    void restartingTheSameActionStartsANewAgeClock() {
        var history = new NagaPoseHistory();
        history.receive(sample(1, 4, NagaAction.BITE, 80, 0), 10);
        history.receive(sample(2, 5, NagaAction.BITE, 0, 2), 11);
        assertEquals(0, history.age(11, 0));
        assertEquals(0, history.age(11, .5F), "A new bite must not interpolate backward from the old recovery");
        history.receive(sample(3, 5, NagaAction.BITE, 1, 3), 12);
        assertEquals(.5, history.age(12, .5F));
    }

    @Test
    void undergroundRelocationSnapsPoseInsteadOfSweepingAcrossTheArena() {
        var history = new NagaPoseHistory();
        history.receive(sample(1, 1, NagaAction.BURROW, 89, 0), 10);
        history.receive(sample(2, 2, NagaAction.SUBMERGED, 0, 100), 11);
        assertEquals(100, history.poses(11, .5F).get(0).center().x);
        history.receive(sample(3, 3, NagaAction.EMERGE, 0, 200), 12);
        assertEquals(200, history.poses(12, .5F).get(0).center().x);
        history.receive(sample(4, 3, NagaAction.EMERGE, 1, 202), 13);
        assertEquals(201, history.poses(13, .5F).get(0).center().x, 1e-6);
    }
}
