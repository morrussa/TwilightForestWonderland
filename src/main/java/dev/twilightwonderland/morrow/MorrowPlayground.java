package dev.twilightwonderland.morrow;

import dev.twilightwonderland.decor.WonderlandDecorContent;
import dev.twilightwonderland.decor.WonderlandSwingBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import static dev.twilightwonderland.morrow.MorrowLandmarks.*;
import static dev.twilightwonderland.morrow.MorrowLandmarks.LIGHT;
import static dev.twilightwonderland.morrow.MorrowLandmarks.STONE;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

final class MorrowPlayground {
    static void build(Plot p) {
        p.avenues(0);
        carousel(p.at(14, 0, -14, Rotation.NONE));
        slide(p.at(-14, 0, -14, Rotation.NONE));
        swings(p.at(-11, 0, 23, Rotation.NONE));
        lookout(p);
        // The empty sandpit still has a half-built castle and a bucket.
        Plot pit = p.at(14, 0, 14, Rotation.NONE);
        pit.disc(-1, 8, SANDSTONE, JADE);
        pit.disc(-1, 7, SAND, SMOOTH_SANDSTONE);
        for (Rotation turn : Rotation.values()) {
            Plot corner = pit.at(0, 0, 0, turn);
            corner.column(2, 0, turn.ordinal() == 2 ? 0 : 2, 2, CUT_SANDSTONE);
            corner.set(1, 0, 2, SANDSTONE);
            corner.set(-1, 0, 2, SANDSTONE);
            corner.lamp(8, 6);
            for (int x = -2; x <= 2; x++) corner.set(x, 0, 8, facing(SPRUCE_STAIRS, SOUTH));
        }
        pit.set(-4, 0, 2, CAULDRON);
        for (Rotation turn : Rotation.values()) {
            Plot q = p.at(0, 0, 0, turn);
            q.lamp(5, 5);
            q.lamp(5, 27);
            q.lamp(-5, 27);
        }
    }

    private static void swings(Plot p) {
        p.box(-4, -1, -3, 4, -1, 3, BIRCH_PLANKS);
        for (int s : new int[]{-1, 1}) {
            p.set(3 * s, -1, 0, MOSSY_STONE_BRICKS);
            p.column(3 * s, 0, 4, 0, DARK_OAK_LOG);
            p.set(4 * s, 0, 0, facing(DARK_OAK_STAIRS, s > 0 ? WEST : EAST));
            p.set(3 * s, 4, -1, bracket(DARK_OAK_STAIRS, SOUTH));
            p.set(3 * s, 4, 1, bracket(DARK_OAK_STAIRS, NORTH));
            p.pendant(4 * s, 4, 3, 0);
            p.set(3 * s, 6, 0, DARK_OAK_SLAB);
            p.set(s, 6, 0, MOSS_CARPET);
        }
        for (int x = -4; x <= 4; x++) {
            p.set(x, 5, 0, DARK_OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Axis.X));
        }
        for (int x : new int[]{-1, 1}) {
            p.set(x, 1, 0, WonderlandDecorContent.WONDERLAND_SWING.get().defaultBlockState()
                    .setValue(WonderlandSwingBlock.FACING, SOUTH).setValue(WonderlandSwingBlock.BROKEN, false));
        }
    }

    private static void lookout(Plot p) {
        // Approach from the west of the swings; no posts, deck or handrails in their sightline.
        for (int i = 0; i < 10; i++) {
            for (int x = -20; x <= -18; x++) {
                p.set(x, i, 16 + i, facing(x == -19 ? STONE_STEP : BLUE_STEP, SOUTH));
                p.set(x, i - 1, 16 + i, STONE);
            }
            for (int x : new int[]{-21, -17}) {
                p.set(x, i, 16 + i, JADE);
                p.set(x, i + 1, 16 + i, BIRCH_FENCE);
                if (i % 3 == 0) p.column(x, 0, i - 1, 16 + i, FLUTE);
            }
        }
        for (int x = -21; x <= -6; x++) {
            int end = x < -16 ? 28 : x < -14 ? 30 : 32;
            p.box(x, 9, 26, x, 9, end, BIRCH_PLANKS);
            p.set(x, 9, end, (x + 11) % 7 == 0 ? MARK : BLUE);
            // Recess the middle balustrade: its top edge used to bisect the entire roofscape.
            p.set(x, 10, end, x >= -14 && x <= -8 ? BLUE_CAP : DAWN);
            if (x >= -16 || x == -21) p.set(x, 10, 26, BIRCH_FENCE);
        }
        for (int x : new int[]{-20, -16, -7}) {
            for (int z : new int[]{26, x == -20 ? 28 : 30}) {
                p.column(x, 0, 8, z, FLUTE);
                p.set(x, 8, z, BRASS);
            }
        }
        p.box(-6, 10, 26, -6, 10, 32, BIRCH_FENCE);
        p.box(-21, 10, 26, -21, 10, 28, BIRCH_FENCE);
        p.set(-11, 9, 29, SEAL);
        p.set(-11, 9, 30, LIGHT);
    }

    private static void slide(Plot p) {
        p.box(-2, 5, -2, 2, 5, 2, GREEN);
        for (int side : new int[]{-1, 1}) {
            p.column(2 * side, 0, 8, -2, FLUTE);
            p.column(2 * side, 0, 8, 2, FLUTE);
            p.box(2 * side, 6, -1, 2 * side, 6, 1, BIRCH_FENCE);
        }
        p.box(-3, 9, -3, 3, 9, 3, JADE);
        p.box(-2, 10, -2, 2, 10, 2, IVORY);
        for (Rotation turn : Rotation.values()) {
            Plot edge = p.at(0, 0, 0, turn);
            for (int i = -2; i <= 2; i++) edge.set(i, 10, 3, i == 0 ? MARK : JADE_CAP);
        }
        p.set(0, 11, 0, LIGHT);
        for (int i = 0; i < 6; i++) {
            int z = 3 + i;
            for (int x = -1; x <= 1; x++) {
                p.set(x, i, -8 + i, facing(BIRCH_STAIRS, SOUTH));
                p.set(x, i - 1, -8 + i, BLUE);
                p.set(x, 5 - i, z, facing(JADE_STEP, NORTH));
                p.set(x, 4 - i, z, GREEN);
            }
            for (int s : new int[]{-2, 2}) {
                p.set(s, 6 - i, z, IVORY);
                p.set(s, i + 1, -8 + i, IVORY);
            }
        }
    }

    private static void carousel(Plot p) {
        p.disc(-1, 10, GREEN, BLUE);
        p.disc(0, 8, BIRCH_PLANKS, BRASS);
        p.box(-1, 1, -1, 1, 8, 1, FLUTE);
        for (Rotation turn : Rotation.values()) {
            Plot q = p.at(0, 0, 0, turn);
            for (int x = -2; x <= 2; x++) q.set(x, 0, 9, facing(STONE_STEP, NORTH));
            q.box(0, 7, 0, 0, 7, 8, BRASS);
            q.pendant(0, 7, 5, 8);
            horse(q, 0, 5, 2, IVORY);
            horse(q, -4, 4, 1, STRIPPED_SPRUCE_WOOD);
        }
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) {
            int r = radial(x, z);
            if (r > 9) continue;
            int stripe = (int) Math.round(Math.atan2(x, z) * 8 / Math.PI);
            int h = 8 + (9 - r) / 2;
            p.set(x, h, z, stripe % 2 == 0 ? JADE : IVORY);
            if (r == 9) {
                p.set(x, 7, z, (x + z) % 3 == 0 ? LIGHT : BLUE);
                p.set(x, h + 1, z, stripe % 2 == 0 ? JADE_CAP : STONE_CAP);
            }
        }
        p.set(0, 13, 0, MARK);
        p.set(0, 14, 0, LIGHTNING_ROD);
    }

    private static void horse(Plot p, int x, int z, int h, Block body) {
        p.column(x, 1, 9, z, DARK_OAK_FENCE);
        p.set(x, h + 1, z, body);
        p.set(x, h + 2, z, RED_CARPET);
        p.set(x - 1, h + 1, z, facing(SPRUCE_STAIRS, EAST));
        p.set(x + 1, h + 1, z, body);
        p.set(x + 1, h + 2, z, body);
        p.set(x + 2, h + 2, z, BIRCH_SLAB);
        p.set(x + 1, h + 3, z, SPRUCE_FENCE);
        for (int s : new int[]{-1, 1}) p.set(x + s, h, z, DARK_OAK_FENCE);
    }
}
