package dev.twilightwonderland.morrow;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class ArchipelagoTest {
    @Test void connectedAndStableAcrossChunkEdges() {
        for (long seed : new long[]{0, 42, -1, Long.MIN_VALUE}) {
            for (int i = -128; i <= 128; i++) for (int lane = -3; lane <= 3; lane++) {
                assertEquals(160, Archipelago.column(Archipelago.island(seed, i, lane), i, lane).top());
                assertEquals(160, Archipelago.column(Archipelago.island(seed, lane, i), lane, i).top());
            }
        }
    }

    @Test void distantCellsRemainBoundedAndIndependentOfOrder() {
        for (int u : new int[]{-230000, -128, -2, 2, 128, 230000}) {
            int x = u * 128;
            var island = Archipelago.island(42, x, x);
            assertEquals(-1, island.district());
            assertNotEquals(island, Archipelago.island(43, x, x));
            assertEquals(island, Archipelago.island(42, x - 64, x + 63));
            assertEquals(island.y(), Archipelago.column(island, island.x(), island.z()).top());
            for (int i = -64; i < 64; i++) {
                var col = Archipelago.column(island, x + i, island.z());
                assertTrue(col.bottom() >= 0 && col.top() <= 320);
                assertTrue(Archipelago.column(island, x + i, x - 64).empty());
                assertTrue(Archipelago.column(island, x + i, x + 63).empty());
            }
        }
    }
}
