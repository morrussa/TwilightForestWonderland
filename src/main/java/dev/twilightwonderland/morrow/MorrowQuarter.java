package dev.twilightwonderland.morrow;

import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import static dev.twilightwonderland.morrow.MorrowLandmarks.*;
import static dev.twilightwonderland.morrow.MorrowLandmarks.GRASS;
import static dev.twilightwonderland.morrow.MorrowLandmarks.LIGHT;
import static dev.twilightwonderland.morrow.MorrowLandmarks.STONE;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** A fire crossed the tiled street. One blue room is still set for tea. */
final class MorrowQuarter {
    private enum Use { HOME, RABBIT, BAKER, BOOKS, SCHOOL }

    /** The far streets share the same trades and carpentry, but never her room or its crest. */
    static void tenement(Plot p, long salt) {
        int style = (int)(salt & 15);
        house(p, (int)((salt >>> 5) % 12), switch (style) {
            case 0 -> Use.BAKER;
            case 1 -> Use.SCHOOL;
            case 2 -> Use.BOOKS;
            default -> Use.HOME;
        });
    }

    static void build(Plot p) {
        p.avenues(6);
        for (Rotation turn : Rotation.values()) {
            Plot lane = p.at(0, 0, 0, turn);
            int n = turn.ordinal() * 3;
            // Four broken arcs leave the stalk and both landing axes clear.
            for (int x = 1; x <= 5; x++) for (int z = 1; z <= 5; z++) {
                if (radial(x, z) == 5) lane.set(x, -1, z, x == 3 ? MARK : BLUE);
            }
            lane.box(-27, -1, -17, -4, -1, -15, STONE);
            lane.box(-17, -1, -27, -15, -1, -4, STONE);
            for (int i = 7; i <= 25; i += 6) {
                lane.set(-i, -1, -16, BLUE);
                lane.set(-16, -1, -i, BLUE);
            }
            if ((n & 1) == 0) lane.lamp(-16, -16);
            else lane.lamp(-5, -26);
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
            MorrowGrove.tree(lane.at(-22, 0, -22, Rotation.NONE), 43 + n, 9 + n / 3, n == 3);
            verge(lane, n);
        }
    }

    private static void verge(Plot p, int n) {
        // The side of each former garden nearest the fire is missing.
        for (int i = 6; i < 34; i++) {
            long s = Archipelago.mix(42 + n, i, 8);
            if ((s & 7) < 5) p.set(-4, -1, -i, ASH);
            if ((s & 7) == 1) p.set(-4, 0, -i, GRASS);
            if (i >= 14 && i <= 17 || i >= 25 && i < 28) continue;
            if ((s & 24) != 0) p.set(-4, 0, -i, LEAF);
            if ((s & 63) == 17) p.set(-4, 1, -i, LEAF);
        }
        for (int i = 8; i < 24; i++) {
            if (i % 8 == 0) continue;
            p.set(-i, -1, -29, ASH);
            p.set(-i, 0, -29, i % 3 == 0 ? GRASS : LEAF);
        }
        // Frames of the outer terrace; the roof and the last bay have fallen into the void.
        for (int i = 0; i < 4; i++) {
            int x = -9 - i * 6, h = 7 + (n + i) % 4;
            p.column(x, -2, 0, -32, STONE);
            p.column(x, 1, i == 3 ? 2 : h, -32, CHAR);
            if (i == 3) continue;
            p.set(x, h, -32, IVORY);
            if (i < 2) for (int j = 0; j <= 6; j++) {
                int y = 9 - (j - 3) * (j - 3) / 3;
                p.column(x - j, y, 9, -32, WOOD);
                p.set(x - j, 10, -32, STONE_CAP);
                if (j == 1 || j == 5) p.column(x - j, y - 1, y, -32, LEAF);
            }
        }
        if (n != 6) MorrowGrove.tree(p.at(-10, 0, -31, Rotation.CLOCKWISE_90), 129 + n, 12, n == 9);
    }

    private static void house(Plot p, int time, Use use) {
        boolean publicHall = use == Use.SCHOOL;
        boolean shop = use == Use.BAKER || use == Use.BOOKS;
        boolean burned = use == Use.HOME && time % 2 != 0;
        int eave = publicHall ? 7 : shop ? 5 : 4;
        Block roof = time % 3 == 1 ? STONE_STEP : JADE_STEP;
        p.box(-4, -1, -4, 4, -1, 4, STONE);
        p.box(-3, -1, -3, 3, -1, 3, WOOD);
        for (Rotation rot : Rotation.values()) {
            Plot wall = p.at(0, 0, 0, rot);
            wall.column(-4, 0, eave, 4, CHAR);
            wall.set(-4, 0, 4, IVORY);
            wall.set(-4, eave, 4, beam(Axis.Z));
            for (int x = -3; x <= 3; x++) {
                if (rot == Rotation.NONE && x == 1) {
                    wall.column(x, 3, eave - 1, 4, IVORY);
                } else {
                    boolean window = Math.abs(x) >= 2 || shop && x == -1;
                    wall.set(x, 0, 4, STONE);
                    if (!window || !burned || (x + rot.ordinal()) % 2 == 0)
                        wall.column(x, 1, eave - 2, 4, window ? DAWN : x == -1 ? CHAR : IVORY);
                    wall.set(x, eave - 1, 4, window ? WOOD : IVORY);
                }
                wall.set(x, eave, 4, beam(Axis.X));
                wall.set(x, eave, 5, bracket(x % 3 == 0 ? BLUE_STEP : JADE_STEP, NORTH));
            }
            for (int x : new int[]{-4, 4}) wall.set(x, eave, 5, beam(Axis.Z));
            if ((rot.ordinal() + time) % 3 == 0) {
                wall.column(-3, eave - 2, eave + 1, 5, LEAF);
                wall.set(-2, eave, 5, LEAF);
            }
        }
        for (int i = 0; i <= 4; i++) {
            int w = 4 - i;
            for (int side : new int[]{-1, 1}) {
                if (w > 0) p.box(-w + 1, eave + 1 + i, side * 4, w - 1, eave + 1 + i, side * 4, IVORY);
                if (w == 0) {
                    p.box(0, eave + 1 + i, -4, 0, eave + 1 + i, 4, GREEN);
                } else {
                    var pitch = facing(roof, side < 0 ? EAST : WEST);
                    for (int z = -4; z <= 4; z++) {
                        if (burned && side > 0 && Math.abs(z + 1) + Math.abs(w - 2) < 4) {
                            if (z % 3 == 0) p.set(w, eave + 1 + i, z, beam(Axis.X));
                        } else p.set(w * side, eave + 1 + i, z, pitch);
                    }
                }
                for (int z : new int[]{-5, 5}) {
                    p.set(side * w, eave + 1 + i, z, w == 0 ? MARK : STONE);
                }
                if (w == 0) break;
            }
        }
        if (time % 3 != 0) {
            p.column(3, eave + 1, eave + 4, -2, INK);
            p.set(3, eave + 5, -2, BLUE_CAP);
        }
        if (!burned) p.pendant(0, eave + 4, eave - 1, 0);
        p.box(-1, eave + 1, 4, 1, eave + 3, 4, INK);
        // Radius two resolves all twelve hours, including the 4/5 and 10/11 diagonals.
        double angle = time * Math.PI / 6;
        p.set(0, eave + 2, 5, SEAL);
        p.set((int) Math.round(2 * Math.sin(angle)), eave + 2 + (int) Math.round(2 * Math.cos(angle)), 5, BRASS);
        p.set(0, 0, 4, facing(CHISELED_BOOKSHELF, SOUTH));
        p.set(0, 1, 4, use == Use.RABBIT ? POTTED_BLUE_ORCHID : FLOWER_POT);
        p.set(-3, 0, 5, BARREL);
        p.set(-3, 1, 5, time % 2 == 0 ? POTTED_DEAD_BUSH : FLOWER_POT);
        p.box(0, 0, 2, 1, 0, 3, use == Use.RABBIT ? LIGHT_BLUE_CARPET : LIGHT_GRAY_CARPET);
        if (publicHall) {
            p.box(-2, 1, -4, 2, 3, -4, INK);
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
            p.set(0, eave + 9, 0, JADE_CAP);
        } else if (shop) {
            for (int x = -4; x <= 4; x++) {
                if (x != -2) p.set(x, 3, 5, x % 2 == 0 ? STONE_CAP : JADE_CAP);
            }
            p.box(-3, 0, -1, 1, 0, -1, SPRUCE_PLANKS);
            p.box(-3, 0, -3, 3, 2, -3, use == Use.BAKER ? INK : BOOKSHELF);
            if (use == Use.BAKER) {
                for (int x = -2; x <= 2; x += 2) p.set(x, 1, -3, facing(SMOKER, SOUTH));
            }
            p.set(-2, 1, -1, use == Use.BAKER ? CAKE : LECTERN);
            p.set(0, 1, -1, use == Use.BAKER ? FLOWER_POT : CHISELED_BOOKSHELF);
            p.set(1, 1, -1, LANTERN);
            p.set(3, 0, 2, CRAFTING_TABLE);
        } else {
            home(p, use == Use.RABBIT, time);
        }
    }

    private static void home(Plot p, boolean old, int time) {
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
            p.set(0, 2, -3, facing(LIGHT_BLUE_WALL_BANNER, SOUTH));
            p.set(0, 3, -4, SEAL);
            p.set(-1, 0, -3, BOOKSHELF);
            p.set(-1, 1, -3, POTTED_LILY_OF_THE_VALLEY);
            // The same crossed-out crest is buried under her low seat at the court.
            p.set(-2, 0, 1, SEAL);
            p.set(-2, 1, 1, FLOWER_POT);
            p.set(-1, 0, 1, STRIPPED_OAK_LOG);
            p.set(-1, 1, 1, CAKE.defaultBlockState().setValue(BlockStateProperties.BITES, 5));
            p.set(1, 0, -3, BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, SOUTH));
            p.set(1, 0, -2, facing(SPRUCE_TRAPDOOR, SOUTH).setValue(BlockStateProperties.OPEN, true));
            p.set(1, 1, -3, WHITE_CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 2));
        } else if (time % 3 == 1) {
            p.set(3, 0, 1, LOOM);
            p.set(2, 0, -2, LIGHT_GRAY_WOOL);
            p.set(2, 1, -2, WHITE_CARPET);
            p.set(-2, 1, 1, POTTED_DEAD_BUSH);
        } else {
            p.set(1, 0, -3, CARTOGRAPHY_TABLE);
            p.set(1, 1, -3, CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 3));
            p.set(0, 0, -3, facing(LECTERN, SOUTH));
        }
    }

    private static void garden(Plot p) {
        p.disc(-1, 5, ASH, STONE);
        p.box(-1, -1, -4, 1, -1, 5, IVORY);
        p.box(-5, -1, -1, 5, -1, 1, IVORY);
        for (Rotation turn : Rotation.values()) {
            Plot q = p.at(0, 0, 0, turn);
            q.set(2, 0, 2, GRASS);
            q.set(3, 0, 2, GRASS);
            q.set(2, 0, 3, LEAF);
            q.box(2, 0, 4, 3, 0, 4, LEAF);
            for (int x = -1; x <= 1; x++) q.set(x, 0, 4, facing(SPRUCE_STAIRS, SOUTH));
        }
        MorrowGrove.tree(p, 87, 10, false);
    }
}
