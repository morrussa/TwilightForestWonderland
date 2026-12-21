package dev.twilightwonderland.morrow;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class ArchipelagoTest {
    @Test void lookoutFramesARoofscapeEvenWithTheTallestSpire() {
        assertTrue(Archipelago.CLOUD_DECK < Archipelago.STREET);
        for (int seed = 0; seed < 4096; seed++) {
            var front = Archipelago.island(seed, -139, 128);
            assertEquals(-1, front.district());
            assertTrue(front.y() > Archipelago.CLOUD_DECK);
            assertTrue(front.radius() >= Math.hypot(15, 15) + 10); // At least nine plots.
            assertEquals(front, Archipelago.island(seed, -192, 64));
            assertEquals(front, Archipelago.island(seed, -65, 191));
            for (int style = 0; style < 128; style++) {
                int tip = (style & 64) == 0 ? 0 : 3 + (style & 3);
                assertTrue(front.y() + Archipelago.buildingHeight(front, style) + tip <= 156);
            }
        }
        assertEquals(41, Archipelago.buildingHeight(Archipelago.island(42, -128, 256), 127));
    }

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
