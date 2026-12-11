package dev.twilightwonderland.client.item;

import dev.twilightwonderland.combat.revolver.RevolverTiming;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RevolverDrumTest {
    private static final float EPSILON = 0.0001F;
    private static final float SETTLED = Float.POSITIVE_INFINITY;

    @Test
    void everyConfirmedShotTurnsOneStepAndStaysThereIncludingAcrossWrap() {
        for (int shots = 1; shots <= 13; shots++) {
            float before = RevolverDrum.sample(shots - 1, SETTLED).degrees();
            float previous = 0;
            for (int i = 0; i <= 100; i++) {
                float age = i / 20.0F;
                float turn = Mth.wrapDegrees(RevolverDrum.sample(shots, age).degrees() - before);
                assertTrue(turn >= previous - EPSILON && turn - previous < 2.0F);
                if (age == 0) assertEquals(0, turn, EPSILON);
                if (age == 2.75F) assertEquals(30, turn, EPSILON);
                previous = turn;
            }
            assertEquals(60, previous, EPSILON);
            assertEquals(RevolverDrum.sample(shots, 5), RevolverDrum.sample(shots, SETTLED));
        }
    }

    @Test
    void survivingRoundsKeepTheirMeshLocalWellsWhileTheActualCylinderMoves() {
        for (float side : new float[]{-1, 1}) {
            for (int shots = 0; shots < 6; shots++) {
                int first = (shots + 4) % 6, next = (first + 1) % 6;
                var before = RevolverDrum.sample(shots, SETTLED);
                var beforeRig = rig(RevolverReloadMotion.idle(first, 6, -side), side, before);
                for (int i = 1; i < 6; i++) {
                    int slot = (first + i) % 6;
                    var well = before.socket(slot, first);
                    var start = position(beforeRig.cylinder, well);
                    float previous = 0;
                    for (float age = 0; age <= 5; age += 0.25F) {
                        var drum = RevolverDrum.sample(shots + 1, age);
                        var rig = rig(RevolverReloadMotion.idle(next, 5, -side), side, drum);
                        assertEquals(well, drum.socket(slot, next));
                        float travel = start.distance(position(rig.cylinder, well));
                        if (age == 0) assertEquals(0, travel, EPSILON);
                        assertTrue(travel >= previous - EPSILON);
                        previous = travel;
                        assertEquals(0, position(beforeRig.carrier, well).distance(position(rig.carrier, well)), EPSILON);
                    }
                    // One sixth of a circle: the chord length equals the radius, at item scale 0.9.
                    assertEquals(0.9F * 0.98F / 16, previous, EPSILON);
                }
            }
        }
    }

    @Test
    void reloadHandMeetsTheIndexedWellAndPackingSlotsDoesNotRewindTheDrum() {
        int first = 5, target = 1;
        var frame = RevolverReloadMotion.keyframe(RevolverTiming.insertionSeatTick(0), RevolverTiming.reloadDuration(1),
                first, 3, 1, -1);
        for (int shots = 0; shots < 6; shots++) {
            var drum = RevolverDrum.sample(shots, SETTLED);
            var rig = rig(frame, 1, drum);
            var well = drum.socket(target, first);
            assertEquals(0, rig.support(frame.support(), true).distance(position(rig.cylinder, well)), EPSILON);
            assertEquals(well, drum.socket(2, 0));
        }
    }

    private static Vector3f position(Matrix4f parent, RevolverReloadMotion.Point p) {
        return parent.transformPosition(p.x(), p.y(), p.z(), new Vector3f());
    }

    private static RevolverViewRig rig(RevolverReloadMotion.Frame frame, float side, RevolverDrum drum) {
        return new RevolverViewRig(frame, side, 1, RevolverDraw.Offset.REST, RevolverRecoil.State.REST, drum, 0, 0, 0);
    }
}
