package dev.twilightwonderland.morrow;

import dev.twilightwonderland.isolation.IsolationArea;
import dev.twilightwonderland.isolation.IsolationDirectory;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class MorrowTravelTest {
    @Test
    void shortStalkStillReachesFullMistBelowTheCeiling() {
        assertEquals(85, MorrowTravelStalk.height(168, 256));
        assertEquals(0, MorrowTravelStalk.height(255, 256));
        for (int y = 220; y <= 249; y++) {
            int height = MorrowTravelStalk.height(y, 256);
            assertTrue(height >= 4 && y + height + 2 < 256);
            var climb = new MorrowTravelStalk.Climb(new BlockPos(-45, y, -9), height);
            assertEquals(0, climb.progress(y - 1));
            assertTrue(climb.progress(y + 1) > 0 && climb.progress(y + 1) < 1);
            assertEquals(1, climb.progress(y + height - 1));
        }
    }

    @Test void keyTurnsOnlyInTheLastFourBlocksAndOnTheCutEnd() {
        for (int ceiling : new int[]{256, 320}) {
            int soil = 168;
            int cutEnd = soil + MorrowTravelStalk.height(soil, ceiling);
            assertFalse(MorrowTravel.atLimit(soil + 32, ceiling));
            assertFalse(MorrowTravel.atLimit(ceiling - 4.01, ceiling));
            assertTrue(MorrowTravel.atLimit(cutEnd - 1, ceiling));
            assertTrue(MorrowTravel.atLimit(cutEnd + 1, ceiling));
            assertTrue(MorrowTravel.atLimit(ceiling, ceiling));
            assertFalse(MorrowTravel.atLimit(ceiling + 1, ceiling));
        }
    }

    @Test
    void arrivalIsNotTheReturnTriggerAndSneakingMustBeContinuous() {
        assertEquals(new BlockPos(0, 160, 0), MorrowTravel.SPAWN);
        assertEquals(new BlockPos(0, 159, 3), MorrowTravel.RETURN);
        assertNotEquals(MorrowTravel.SPAWN.below(), MorrowTravel.RETURN);
        int held = 0;
        for (int i = 0; i < 19; i++) held = MorrowTravel.held(held, true);
        assertEquals(0, MorrowTravel.held(held, false));
        assertEquals(20, MorrowTravel.held(held, true));
    }

    @Test
    void retiredAndResetBranchesCannotBeResurrected(@TempDir Path dir) throws IOException {
        var directory = new IsolationDirectory(dir.resolve("index.dat"));
        var region = directory.region(IsolationArea.at(new BlockPos(-513, 168, 100)));
        var origin = UUID.randomUUID();
        var retained = UUID.randomUUID();
        var trip = new CompoundTag();
        trip.putUUID("Branch", origin);
        trip.putLong("Epoch", region.epoch);
        region.branches.put(origin, false);
        region.branches.put(retained, true);
        assertEquals(origin, MorrowTravel.returnBranch(trip.copy(), region, false));
        assertTrue(region.settle().contains(origin));
        assertEquals(retained, MorrowTravel.returnBranch(trip, region, true));
        assertNull(MorrowTravel.returnBranch(new CompoundTag(), region, false));
        region.resetComplete();
        region.branches.put(origin, false);
        assertNull(MorrowTravel.returnBranch(trip, region, true));
    }
}
