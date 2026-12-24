package dev.twilightwonderland.client.grapple;

import dev.twilightwonderland.grapple.GrappleManager.Phase;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GrappleClientStateTest {
    @Test
    void idleAndCooldownUpdatesKeepReturnAnchorUntilNextShot() {
        var entry = new GrappleClientState.Entry(42);
        Vec3 hit = new Vec3(2.5, 5.2, 12.94);
        entry.updateAnchor(Phase.SWINGING, hit, Direction.NORTH);
        entry.updateAnchor(Phase.IDLE, Vec3.ZERO, Direction.UP);
        entry.updateAnchor(Phase.IDLE, Vec3.ZERO, Direction.UP);
        assertEquals(hit, entry.anchorPos);
        assertEquals(Direction.NORTH, entry.anchorFace);
        Vec3 next = new Vec3(12, 7, 4);
        entry.updateAnchor(Phase.SEAT_ANCHORED, next, Direction.WEST);
        assertEquals(next, entry.anchorPos);
        assertEquals(Direction.WEST, entry.anchorFace);
    }
}
