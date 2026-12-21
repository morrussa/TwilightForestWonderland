package dev.twilightwonderland.morrow;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;

import static dev.twilightwonderland.morrow.MorrowLandmarks.*;
import static dev.twilightwonderland.morrow.MorrowLandmarks.LIGHT;
import static dev.twilightwonderland.morrow.MorrowLandmarks.STONE;
import static net.minecraft.world.level.block.Blocks.*;

/** Court 42. Sixteen different punched constellations in the backs of the empty chairs. */
final class MorrowCourt {
    private static final Block[] STARS = {LIGHT, JADE, BRASS, LAPIS_BLOCK};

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
        p.set(0, 2, 0, LIGHT);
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
                q.column(x, 3, top - 2, 24, STONE);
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
            p.set(x, 2, z, CYAN_CARPET);
            p.set(x - 1, 0, z, STONE);
            p.set(x + 1, 0, z, STONE);
        }
        p.column(x, 0, top, z + 1, WOOD);
        p.set(x, top, z + 1, index == 0 ? SEAL : trim);
        p.set(x, top - 1, z + 1, STARS[index % 4]);
        p.set(x, top + 1, z + 1, DARK_OAK_SLAB);
        if (index != 0 && radial(x, z - 1) <= 9) p.set(x, 3, z - 1, WHITE_CARPET);
    }
}
