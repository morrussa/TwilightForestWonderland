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
        assertFalse(NagaRoar.crosses(Vec3.ZERO, box.move(20, 0, 0), 0, NagaRoar.RANGE));
        assertEquals(NagaRoar.RANGE, NagaRoar.radius(1000));
    }
}
