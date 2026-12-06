package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NagaRoarTest {
    @Test void waveReachesAPlayerOnceAndStopsAtItsVisibleRadius() {
        var box = new AABB(8.2, -1, -.3, 8.8, 1, .3);
        int contacts = 0;
        for (int age = NagaAction.ROAR.eventTick() + 1; age <= NagaAction.ROAR.eventTick() + NagaRoar.WAVE_TICKS; age++)
            if (NagaRoar.crosses(Vec3.ZERO, box, NagaRoar.radius(age - 1), NagaRoar.radius(age))) contacts++;
        assertEquals(1, contacts);
        assertFalse(NagaRoar.crosses(Vec3.ZERO, box.move(26, 0, 0), 0, NagaRoar.RANGE));
        var outer = box.move(22, 0, 0);
        int release = NagaAction.ROAR.eventTick();
        assertEquals(24, NagaRoar.radius(release + 12));
        assertFalse(NagaRoar.crosses(Vec3.ZERO, outer, 0, NagaRoar.radius(release + 12)));
        assertTrue(NagaRoar.crosses(Vec3.ZERO, outer, NagaRoar.radius(release + 15), NagaRoar.radius(release + 16)));
        assertEquals(32, NagaRoar.radius(1000));
    }
    @Test void theSameRingReachesOnAllSidesAndHasAHeightLimit() {
        var east = new AABB(18, -1, -.3, 18.6, 1, .3);
        assertTrue(NagaRoar.crosses(Vec3.ZERO, east, 17, 19));
        assertTrue(NagaRoar.crosses(Vec3.ZERO, east.move(-36, 0, 0), 17, 19));
        assertTrue(NagaRoar.crosses(Vec3.ZERO, east.move(-18, 0, -18), 17, 19));
        assertTrue(NagaRoar.crosses(Vec3.ZERO, east.move(0, 6, 0), 17, 19));
        assertFalse(NagaRoar.crosses(Vec3.ZERO, east.move(0, NagaRoar.HEIGHT + 2, 0), 0, NagaRoar.RANGE));
        assertFalse(NagaRoar.crosses(Vec3.ZERO, east.move(0, -NagaRoar.HEIGHT - 2, 0), 0, NagaRoar.RANGE));
    }
}
