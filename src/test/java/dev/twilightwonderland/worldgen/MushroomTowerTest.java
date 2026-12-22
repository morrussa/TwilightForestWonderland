package dev.twilightwonderland.worldgen;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Read the shipping templates, including the seams between the stairwell and the streets. */
final class MushroomTowerTest {
    private record Pos(int x, int y, int z) {}
    private final Map<Pos, CompoundTag> town = new HashMap<>();

    private void load() throws IOException {
        Path root = Path.of("src/main/resources/data/twilight_wonderland/structures/mushroom_tower");
        for (int i = 0; i < 5; i++) for (int j = 0; j < 5; j++) {
            if (Math.abs(i - 2) == 2 && Math.abs(j - 2) == 2) continue;
            var column = NbtIo.readCompressed(root.resolve("town_" + i + "_" + j + ".nbt").toFile());
            assertTrue(column.getList("entities", Tag.TAG_COMPOUND).isEmpty());
            var palette = column.getList("palette", Tag.TAG_COMPOUND);
            var entries = column.getList("blocks", Tag.TAG_COMPOUND);
            for (int n = 0; n < entries.size(); n++) {
                var entry = entries.getCompound(n);
                var pos = entry.getList("pos", Tag.TAG_INT);
                int x = pos.getInt(0), y = pos.getInt(1), z = pos.getInt(2);
                assertTrue(x >= 0 && x < 16 && z >= 0 && z < 16 && y >= 0 && y < 120);
                var state = palette.getCompound(entry.getInt("state"));
                assertFalse(state.getString("Name").isBlank());
                assertNull(town.put(new Pos(16 * i - 40 + x, y, 16 * j - 40 + z), state));
            }
        }
    }

    private void clear(int x, int y, int z) {
        for (int k = 1; k <= 2; k++) {
            var p = new Pos(x, y + k, z);
            if (town.containsKey(p)) {
                String name = town.get(p).getString("Name");
                assertTrue(name.equals("minecraft:air") || name.equals("minecraft:ladder")
                        || name.endsWith("_wall_sign"), () -> "Blocked path at " + p + " by " + name);
            }
        }
    }

    @Test void tenAscendingFlightsWithThreeClearLanesAndAContinuousRoofLadder() throws IOException {
        load();
        int[] dx = {1, 0, -1, 0}, dz = {0, -1, 0, 1};
        String[] direction = {"east", "north", "west", "south"};
        for (int flight = 0; flight < 10; flight++) {
            int side = flight % 4;
            for (int u = -4; u <= 4; u++) for (int d = 5; d <= 7; d++) {
                int x = dx[side] * u - dz[side] * d, z = dz[side] * u + dx[side] * d;
                int y = 9 * flight + u + 5;
                var p = new Pos(x, y, z);
                var step = town.get(p);
                assertNotNull(step, p::toString);
                assertEquals("minecraft:spruce_stairs", step.getString("Name"), p::toString);
                assertEquals(direction[side], step.getCompound("Properties").getString("facing"), p::toString);
                clear(x, y, z);
            }
            for (int d = 5; d <= 11; d++) {
                int x = dx[side] * 6 - dz[side] * d, z = dz[side] * 6 + dx[side] * d;
                clear(x, 9 * (flight + 1), z);
                if (flight == 9 && d == 7) break;
            }
        }
        for (int y = 91; y <= 106; y++) {
            assertEquals("minecraft:ladder", town.get(new Pos(5, y, -5)).getString("Name"));
            assertEquals("minecraft:stripped_dark_oak_log", town.get(new Pos(6, y, -5)).getString("Name"));
        }
        clear(4, 105, -5);
    }
}
