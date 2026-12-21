package dev.twilightwonderland.morrow;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.BiConsumer;

import static dev.twilightwonderland.morrow.MorrowLandmarks.*;

/** The wind broke the crowns, leaving the longest, blackened limbs exposed. */
final class MorrowGrove {
    private static final Rotation[] TURNS = Rotation.values();

    static void decorate(BiConsumer<BlockPos, BlockState> put, ChunkPos pos, Archipelago.Island main,
                         Archipelago.Drift drift) {
        outcrop(put, pos, drift.crag());
        outcrop(put, pos, drift.chip());
        outcrop(put, pos, drift.sunken());
        // Individual trees are replayed by the chunks touching their crown, never written into a neighbour.
        int count = main.district() >= 0 ? 22 : main.radius() / 2;
        for (int i = 0; i < count; i++) {
            long s = Archipelago.mix(main.salt(), i, 731);
            double angle = (i + (s & 7) * .08) * Math.PI * 2 / count;
            int r = main.radius() - 5 - (int)(s >>> 5 & 7);
            int dx = (int)Math.round(r * Math.cos(angle)), dz = (int)Math.round(r * Math.sin(angle));
            if (main.district() >= 0) {
                if (Math.min(Math.abs(dx), Math.abs(dz)) < 8 || r < 32) continue;
                if (main.district() == 3 && dz > 0 && dx < 0) continue; // the empty swing's view
            } else {
                int u = Math.floorDiv(dx + 7, 15) * 15, v = Math.floorDiv(dz + 7, 15) * 15;
                if (Math.hypot(u, v) + 10 <= main.radius()) continue;
            }
            int x = main.x() + dx, z = main.z() + dz;
            if (!near(pos, x, z, 8)) continue;
            var col = Archipelago.column(main, x, z);
            if (col.empty() || col.bridge()) continue;
            Plot p = new Plot(put, x, col.top(), z, TURNS[(int)(s >>> 9 & 3)]);
            if ((s & 3) == 0) {
                p.column(0, 0, (int)(s >>> 20 & 3), 0, CHAR);
                p.column(1, -1, 0, 0, CHAR);
            } else tree(p, s, 6 + (int)(s >>> 11 & 7), (s & 16) != 0);
        }
    }

    private static boolean near(ChunkPos pos, int x, int z, int reach) {
        return x >= pos.getMinBlockX() - reach && x <= pos.getMaxBlockX() + reach
                && z >= pos.getMinBlockZ() - reach && z <= pos.getMaxBlockZ() + reach;
    }

    private static void outcrop(BiConsumer<BlockPos, BlockState> put, ChunkPos pos, Archipelago.Island rock) {
        int x = rock.x(), z = rock.z(), r = rock.radius();
        if (r == 0 || !near(pos, x, z, Math.max(r, 8))) return;
        long s = rock.salt();
        Plot p = new Plot(put, x, rock.y(), z, TURNS[(int)(s >>> 14 & 3)]);
        if (r > 12 && (s & 4) == 0) {
            // The two surviving bays of a cloister, broken through at the springing of the next arch.
            for (int i = -6; i <= 6; i += 6) {
                p.column(i, -6, 0, 0, STONE);
                p.column(i, 1, i == 6 ? 4 : 10, 0, FLUTE);
                p.set(i, i == 6 ? 5 : 11, 0, SEAL);
            }
            for (int i = -6; i < 3; i++) {
                int h = 11 - (i + 3) * (i + 3) / 3;
                if (i > 0) h = 9;
                p.column(i, h, 12, 0, IVORY);
                p.set(i, 13, 0, i == 2 ? LEAF : BLUE_CAP);
            }
            tree(p.at(-2, -3, 4, Rotation.CLOCKWISE_90), s, 11, true);
        } else if (r > 5) {
            tree(p, s, 5 + r / 3, (s & 8) != 0);
        }
        // Ragged roots follow the actual underside, not the noise height at the island centre.
        for (int i = 0; i < r; i++) {
            long a = Archipelago.mix(s, i, 459);
            int dx = (int)(a & 31) * r / 20 - r * 3 / 4;
            int dz = (int)(a >>> 5 & 31) * r / 20 - r * 3 / 4;
            if (!near(pos, x + dx, z + dz, 0)) continue;
            var col = Archipelago.fragment(rock, x + dx, z + dz);
            if (col.empty()) continue;
            int length = 2 + (int)(a >>> 11 & 7);
            Plot root = new Plot(put, x + dx, col.bottom(), z + dz, Rotation.NONE);
            root.column(0, -length, -1, 0, (a & 256) == 0 ? CHAR : Blocks.BASALT);
            if ((a & 128) != 0) root.column(0, -length - 3, -length - 1, 0, LEAF);
        }
    }

    static void tree(Plot p, long salt, int h, boolean bare) {
        p.column(0, 0, h, 0, CHAR);
        if (h > 8) {
            p.column(1, -1, h - 3, 0, CHAR);
            p.column(0, -1, h / 3, -1, CHAR);
            p.set(-1, 0, 0, beam(Direction.Axis.X));
        }
        for (int i = 0; i < 4; i++) {
            long a = Archipelago.mix(salt, i, 19);
            Plot b = p.at(0, h - 4 + i, 0, TURNS[i]);
            int length = 2 + (int)(a & 1) + (h >= 10 ? 1 : 0);
            for (int j = 1; j <= length; j++) {
                b.set(j, (j - 1) / 2, 0, beam(Direction.Axis.X));
                if (j % 2 == 0) b.set(j, j / 2, 0, CHAR);
            }
            int y = length / 2;
            b.column(length, y, y + 1, 0, CHAR);
            if (bare || (a & 6) == 0) {
                b.set(length, y, 1, beam(Direction.Axis.Z));
                b.set(length, y + 1, 1, CHAR);
            } else crown(b, length, y + 2, 0, h > 8 ? 3 : 2, a);
        }
        if (!bare) crown(p, 0, h + 1, 0, 3, salt);
    }

    static void crown(Plot p, int x, int h, int z, int r, long seed) {
        for (int i = -r; i <= r; i++) for (int k = -r; k <= r; k++) {
            long edge = Archipelago.mix(seed, i, k);
            int d = r * r - i * i - k * k + (int)(edge & 3) - 1;
            if (d < 0) continue;
            int bottom = d < 2 ? 0 : -1;
            if ((edge & 60) == 0 && d < r * r - 1) bottom -= 2 + (int)(edge >>> 8 & 3);
            p.column(x + i, h + bottom, h + Math.min(2, d / r), z + k, LEAF);
        }
    }

    private MorrowGrove() {}
}
