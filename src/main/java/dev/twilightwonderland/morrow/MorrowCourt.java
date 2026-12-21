package dev.twilightwonderland.morrow;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;

import static dev.twilightwonderland.morrow.MorrowLandmarks.*;
import static dev.twilightwonderland.morrow.MorrowLandmarks.LIGHT;
import static dev.twilightwonderland.morrow.MorrowLandmarks.STONE;
import static net.minecraft.world.level.block.Blocks.*;

/** Court 42. Sixteen different punched constellations in the backs of the empty chairs. */
final class MorrowCourt {
    private static final Block[] STARS = {LIGHT, JADE, BRASS, INK};

    static void build(Plot p) {
        p.disc(-1, 29, STONE, GREEN);
        p.disc(-1, 23, IVORY, BLUE);
        p.avenues(15);
        for (int x = -22; x <= 22; x++) for (int z = -22; z <= 22; z++) {
            int r = radial(x, z);
            if (r == 13 || r == 21) p.set(x, -1, z, JADE);
            if (r == 15 && !(x >= 5 && x <= 8 && z < 0)) p.set(x, -1, z, BRASS);
            if (r == 18) p.set(x, -1, z, BLUE);
            if (r < 13 && (x == z || x == -z || x == 0 || z == 0)) p.set(x, -1, z, BLUE);
            if (r == 8 || r == 4) p.column(x, 0, 1, z, r == 8 ? FLUTE : BLUE);
            if (r <= 9) {
                boolean compass = (x == 0 || z == 0 || Math.abs(x) == Math.abs(z)) && r < 7;
                p.set(x, 2, z, r == 9 ? BRASS : r == 8 ? WOOD : r == 6 ? JADE : compass ? BLUE : IVORY);
            }
        }
        // One count per dial stone. At every seventh, extend the hand toward the empty chairs.
        for (int i = 0; i < 42; i++) {
            double a = i * 2 * Math.PI / 42;
            p.set((int) Math.round(18 * Math.sin(a)), -1, (int) Math.round(18 * Math.cos(a)), MARK);
            if (i % 7 == 0) p.set((int) Math.round(17 * Math.sin(a)), -1, (int) Math.round(17 * Math.cos(a)), LIGHT);
        }
        witness(p);
        for (Rotation rot : Rotation.values()) {
            Plot q = p.at(0, 0, 0, rot);
            int index = rot.ordinal() * 4;
            seat(q, 0, 11, index);
            seat(q, 4, 10, index + 1);
            seat(q, 8, 8, index + 2);
            seat(q, -4, 10, index + 3);
            // An interrupted arcade: open quadrants frame sky rather than enclosing the dais.
            for (int x : new int[]{-14, -5, 5, 14}) {
                int top = Math.abs(x) == 5 ? 17 : 13;
                q.box(x - 1, 0, 22, x + 1, 0, 24, INK);
                q.box(x - 1, 1, 22, x + 1, 1, 24, STONE);
                q.box(x - 1, 2, 22, x + 1, 2, 24, GREEN);
                q.column(x, 3, top, 23, FLUTE);
                q.column(x, 3, top - 2, 24, CHAR);
                q.box(x - 1, top - 1, 22, x + 1, top, 24, IVORY);
                q.set(x, top, 22, SEAL);
                q.set(x, top + 1, 23, LIGHT);
                q.set(x, top + 2, 23, JADE);
                q.set(x, top + 3, 23, LIGHTNING_ROD);
            }
            for (int x = -14; x <= 14; x++) {
                int d = Math.abs(x);
                int h = d <= 5 ? 16 - d * d / 5 : 13 - (d - 10) * (d - 10) / 5;
                q.column(x, h - 1, h, 23, IVORY);
                q.set(x, h + 1, 23, d == 0 || d == 10 ? BRASS : JADE_CAP);
                if (d != 5 && d != 14) q.set(x, h, 22, BLUE_CAP);
                if (d == 0 || d == 10) q.pendant(x, h - 2, h - 5, 23);
            }
            q.lamp(16, 16);
            q.lamp(-4, 29);
            q.lamp(4, 29);
            // Four vaults sweep inwards, broken at different heights around the open oculus.
            for (int x : new int[]{-5, 5}) {
                int end = 13 + (rot.ordinal() + x + 5) % 5;
                for (int i = 0; i <= end; i++) {
                    int z = 23 - i, h = 32 - (18 - i) * (18 - i) / 21;
                    q.column(x, h - 1, h + 1, z, CHAR);
                    q.set(x - 1, h, z, IVORY);
                    q.set(x + 1, h, z, IVORY);
                    q.set(x, h + 2, z, i % 6 == 0 ? GREEN : WOOD);
                    if (i == end - 1) q.column(x + 1, h - 4, h + 1, z, LEAF);
                }
            }
        }
    }

    private static void witness(Plot p) {
        // Roots lifted the dial, but stop inside its rim, short of all sixteen seats.
        p.box(-1, 0, -1, 1, 17, 1, CHAR);
        for (Rotation rot : Rotation.values()) {
            Plot q = p.at(0, 0, 0, rot);
            int n = rot.ordinal();
            q.box(-1, 3, 2, 1, 9 + n, 2, CHAR);
            for (int j = 2; j < 8; j++) {
                q.column(0, 3, 3 + (8 - j) * (8 - j) / 9, j, CHAR);
                q.set(1, 3, j, beam(net.minecraft.core.Direction.Axis.Z));
            }
            for (int i = 0; i < 10; i++) {
                int h = 10 + n + i * 3 / 4;
                q.box(-1, h, i + 1, 0, h + (i < 5 ? 3 : 1), i + 1, CHAR);
                if (i >= 5) q.set(1, h, i, CHAR);
            }
            q.column(-1, 17 + n, 20 + n, 10, CHAR);
            MorrowGrove.crown(q, -1, 21 + n, 10, 5, 161 + n);
            MorrowGrove.crown(q, 3, 19 + n, 6, 4, 322 + n);
            q.column(0, 17, 23 + n, 1, CHAR);
            MorrowGrove.crown(q, 1, 23 + n, 3, 5, 42 + n);
        }
    }

    private static void seat(Plot p, int x, int z, int index) {
        int top = index == 0 ? 2 : 4;
        Block trim = STARS[index / 4];
        p.set(x, 0, z, index == 0 ? LIGHT_BLUE_WOOL : BLUE);
        if (index == 0) {
            p.set(x, -1, z, SEAL);
            p.set(x, 1, z, WHITE_CARPET);
            // Three separate loose tufts at the seam and on the footrest.
            p.set(x - 1, 0, z, BIRCH_SLAB);
            p.set(x + 1, 0, z, BIRCH_SLAB);
            p.set(x - 1, 0, z - 1, WHITE_CARPET);
            p.set(x, 0, z - 1, WHITE_CARPET);
            p.set(x + 1, 0, z - 1, WHITE_CARPET);
        } else {
            p.set(x, 1, z, IVORY);
            p.set(x, 2, z, LIGHT_GRAY_CARPET);
            p.set(x - 1, 0, z, STONE);
            p.set(x + 1, 0, z, STONE);
        }
        p.column(x, 0, top, z + 1, CHAR);
        p.set(x, top, z + 1, index == 0 ? SEAL : trim);
        p.set(x, top - 1, z + 1, STARS[index % 4]);
        p.set(x, top + 1, z + 1, DARK_OAK_SLAB);
        if (index != 0 && radial(x, z - 1) <= 9) p.set(x, 3, z - 1, WHITE_CARPET);
    }
}
