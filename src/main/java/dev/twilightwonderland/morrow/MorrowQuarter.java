package dev.twilightwonderland.morrow;

import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import static dev.twilightwonderland.morrow.MorrowLandmarks.*;
import static dev.twilightwonderland.morrow.MorrowLandmarks.LIGHT;
import static dev.twilightwonderland.morrow.MorrowLandmarks.STONE;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Four short lanes of inhabited-scale buildings. The little blue room has no exterior sign. */
final class MorrowQuarter {
    private enum Use { HOME, RABBIT, BAKER, BOOKS, SCHOOL }

    static void build(Plot p) {
        p.avenues(6);
        for (Rotation turn : Rotation.values()) {
            Plot lane = p.at(0, 0, 0, turn);
            int n = turn.ordinal() * 3;
            lane.box(-27, -1, -17, -4, -1, -15, STONE);
            lane.box(-17, -1, -27, -15, -1, -4, STONE);
            lane.lamp(-5, -5);
            lane.lamp(-16, -16);
            lane.lamp(-5, -26);
            lane.lamp(-26, -5);
            house(lane.at(-10, 0, -10, Rotation.NONE), n, switch (turn) {
                case NONE -> Use.RABBIT;
                case CLOCKWISE_90 -> Use.BAKER;
                case CLOCKWISE_180 -> Use.BOOKS;
                default -> Use.HOME;
            });
            house(lane.at(-22, 0, -10, Rotation.COUNTERCLOCKWISE_90), n + 1, Use.HOME);
            if (turn == Rotation.CLOCKWISE_180 || turn == Rotation.NONE) garden(lane.at(-10, 0, -22, Rotation.NONE));
            else house(lane.at(-10, 0, -22, Rotation.NONE), n + 2,
                    turn == Rotation.CLOCKWISE_90 ? Use.SCHOOL : Use.HOME);
            tree(lane, -20, -20);
        }
    }

    private static void house(Plot p, int time, Use use) {
        boolean publicHall = use == Use.SCHOOL;
        boolean shop = use == Use.BAKER || use == Use.BOOKS;
        int eave = publicHall ? 6 : 4;
        Block roof = time % 3 == 0 ? GREEN : time % 3 == 1 ? BLUE : JADE;
        p.box(-4, -1, -4, 4, -1, 4, STONE);
        p.box(-3, -1, -3, 3, -1, 3, BIRCH_PLANKS);
        for (Rotation rot : Rotation.values()) {
            Plot wall = p.at(0, 0, 0, rot);
            wall.column(-4, 0, eave, 4, FLUTE);
            wall.set(-4, 0, 4, BLUE);
            wall.set(-4, eave, 4, SEAL);
            for (int x = -3; x <= 3; x++) {
                if (rot == Rotation.NONE && x == 1) {
                    wall.column(x, 3, eave - 1, 4, IVORY);
                } else {
                    boolean window = Math.abs(x) >= 2 || shop && x == -1;
                    wall.set(x, 0, 4, BLUE);
                    wall.column(x, 1, eave - 2, 4, window ? LIGHT_BLUE_STAINED_GLASS : IVORY);
                    wall.set(x, eave - 1, 4, IVORY);
                }
                wall.set(x, eave, 4, WOOD);
                wall.set(x, eave, 5, bracket(DARK_OAK_STAIRS, NORTH));
            }
        }
        for (int i = 0; i <= 4; i++) {
            int w = 4 - i;
            for (int side : new int[]{-1, 1}) {
                if (w > 0) p.box(-w + 1, eave + 1 + i, side * 4, w - 1, eave + 1 + i, side * 4, IVORY);
                p.box(w * side, eave + 1 + i, -5, w * side, eave + 1 + i, 5, w == 0 ? JADE : roof);
                for (int z : new int[]{-5, 5}) {
                    p.set(side * w, eave + 1 + i, z, w == 0 ? BRASS : STONE);
                }
            }
        }
        p.column(3, eave + 1, eave + 4, -2, BRICKS);
        p.set(3, eave + 5, -2, BRICK_SLAB);
        p.pendant(0, eave + 4, eave - 1, 0);
        p.set(0, eave + 2, 4, INK);
        // A fixed gold hand on a 3x3 dial, each house pointing a different way.
        double angle = time * Math.PI / 6;
        p.set(0, eave + 2, 5, SEAL);
        p.set((int) Math.round(1.6 * Math.sin(angle)), eave + 2 + (int) Math.round(1.6 * Math.cos(angle)), 5, GOLD_BLOCK);
        p.set(0, 0, 4, facing(CHISELED_BOOKSHELF, SOUTH));
        p.set(0, 1, 4, use == Use.RABBIT ? POTTED_BLUE_ORCHID : POTTED_AZURE_BLUET);
        p.set(-3, 0, 5, BARREL);
        p.set(-3, 1, 5, time % 2 == 0 ? POTTED_POPPY : POTTED_DANDELION);
        p.box(0, 0, 2, 1, 0, 3, LIGHT_BLUE_CARPET);
        if (publicHall) {
            p.box(-2, 1, -4, 2, 3, -4, GREEN_TERRACOTTA);
            p.set(0, 0, -2, facing(LECTERN, SOUTH));
            for (int x : new int[]{-2, 0, 2}) {
                for (int z : new int[]{0, 2}) {
                    p.set(x, 0, z, OAK_PLANKS);
                    p.set(x, 0, z + 1, facing(DARK_OAK_STAIRS, SOUTH));
                }
            }
            p.box(-3, 0, -3, -3, 3, -1, BOOKSHELF);
            p.column(0, eave + 6, eave + 7, 0, FLUTE);
            p.set(0, eave + 8, 0, LIGHT);
            p.set(0, eave + 9, 0, JADE);
        } else if (shop) {
            for (int x = -4; x <= 4; x++) {
                p.set(x, 3, 5, x % 2 == 0 ? WHITE_WOOL : (use == Use.BAKER ? ORANGE_WOOL : CYAN_WOOL));
            }
            p.box(-3, 0, -1, 1, 0, -1, SPRUCE_PLANKS);
            p.box(-3, 0, -3, 3, 2, -3, use == Use.BAKER ? BRICKS : BOOKSHELF);
            if (use == Use.BAKER) {
                for (int x = -2; x <= 2; x += 2) p.set(x, 1, -3, facing(SMOKER, SOUTH));
            }
            p.set(-2, 1, -1, use == Use.BAKER ? CAKE : LECTERN);
            p.set(0, 1, -1, use == Use.BAKER ? PUMPKIN : BOOKSHELF);
            p.set(1, 1, -1, LANTERN);
            p.set(3, 0, 2, CRAFTING_TABLE);
        } else {
            home(p, use == Use.RABBIT);
        }
    }

    private static void home(Plot p, boolean old) {
        var bed = facing(old ? LIGHT_BLUE_BED : WHITE_BED, NORTH);
        p.set(-3, 0, -3, bed.setValue(BedBlock.PART, BedPart.HEAD));
        p.set(-3, 0, -2, bed.setValue(BedBlock.PART, BedPart.FOOT));
        p.set(-2, 0, -3, BARREL);
        p.set(-2, 1, -3, LANTERN);
        p.box(2, 0, -3, 3, 2, -3, BOOKSHELF);
        p.set(3, 0, 0, facing(FURNACE, WEST));
        p.set(3, 0, 1, CRAFTING_TABLE);
        p.set(3, 0, 2, facing(CHEST, WEST));
        p.set(-2, 0, 1, STRIPPED_OAK_LOG);
        p.set(-2, 1, 1, LIGHT_GRAY_CARPET);
        p.set(-2, 0, 2, facing(DARK_OAK_STAIRS, SOUTH));
        p.set(-2, 0, 0, facing(DARK_OAK_STAIRS, NORTH));
        p.set(-2, 1, 2, old ? LIGHT_BLUE_CARPET : GRAY_CARPET);
        if (old) {
            p.set(0, 2, -3, facing(BLUE_WALL_BANNER, SOUTH));
            p.set(1, 0, -3, BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, SOUTH));
            p.set(1, 0, -2, facing(SPRUCE_TRAPDOOR, SOUTH).setValue(BlockStateProperties.OPEN, true));
            p.set(1, 1, -3, SEA_PICKLE.defaultBlockState().setValue(BlockStateProperties.PICKLES, 2)
                    .setValue(BlockStateProperties.WATERLOGGED, false));
        }
    }

    private static void garden(Plot p) {
        p.disc(-1, 5, MOSS_BLOCK, STONE);
        p.box(-1, -1, -4, 1, -1, 5, IVORY);
        p.box(-5, -1, -1, 5, -1, 1, IVORY);
        for (Rotation turn : Rotation.values()) {
            Plot q = p.at(0, 0, 0, turn);
            q.set(2, 0, 2, BLUE_ORCHID);
            q.set(3, 0, 2, ALLIUM);
            q.set(2, 0, 3, WHITE_TULIP);
            q.box(2, 0, 4, 3, 0, 4, MOSS_BLOCK);
            for (int x = -1; x <= 1; x++) q.set(x, 0, 4, facing(SPRUCE_STAIRS, SOUTH));
        }
        p.set(0, 0, 0, SEAL);
        p.set(0, 1, 0, FLUTE);
        p.set(0, 2, 0, FLOWERING_AZALEA);
    }

    static void tree(Plot p, int x, int z) {
        p.column(x, 0, 5, z, BIRCH_LOG);
        for (int h = 4; h <= 7; h++) {
            int radius = h == 7 ? 1 : h == 5 ? 3 : 2;
            for (int u = -radius; u <= radius; u++) for (int v = -radius; v <= radius; v++) {
                if (radial(u, v) <= radius && (h > 5 || u != 0 || v != 0)) {
                    Block leaves = (h + u + v) % 4 == 0 ? FLOWERING_AZALEA_LEAVES : AZALEA_LEAVES;
                    p.set(x + u, h, z + v, leaves.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true));
                }
            }
        }
    }
}
