package dev.twilightwonderland.morrow;

import net.minecraft.world.level.block.Rotation;

import static dev.twilightwonderland.morrow.MorrowLandmarks.*;
import static dev.twilightwonderland.morrow.MorrowLandmarks.LIGHT;
import static dev.twilightwonderland.morrow.MorrowLandmarks.STONE;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The handover desk stands beneath two facing half-vaults, like the open pages of a ledger. */
final class MorrowRegistry {
    static void build(Plot p) {
        p.disc(-1, 25, STONE, JADE);
        p.disc(-1, 18, IVORY, BLUE);
        p.avenues(0);
        p.disc(-1, 6, WOOD, BLUE);
        for (Rotation turn : Rotation.values()) {
            Plot wing = p.at(0, 0, 0, turn);
            wing.lamp(5, 24);
            wing.lamp(-5, 24);
            wing.lamp(16, 16);
            wing.box(7, 0, 7, 11, 0, 11, INK);
            wing.box(8, 1, 8, 10, 13, 10, FLUTE);
            wing.column(9, 1, 12, 7, CHAR);
            wing.set(9, 3, 7, MARK);
            wing.set(9, 12, 7, SEAL);
            wing.box(7, 13, 7, 11, 14, 11, IVORY);
            wing.box(8, 15, 8, 10, 15, 10, JADE);
            wing.set(9, 16, 9, LIGHT);
            wing.set(9, 17, 9, LIGHTNING_ROD);
            // Pigeonholes and desks face the four aisles. Avoid rows of ticking containers.
            wing.box(5, 0, 14, 14, 0, 14, WOOD);
            wing.box(5, 1, 14, 14, 3, 14, CHISELED_BOOKSHELF);
            wing.box(5, 4, 14, 14, 4, 14, BLUE);
            for (int x : new int[]{5, 8, 11, 14}) {
                wing.column(x, 0, 3, 14, CHAR);
                wing.set(x, 2, 14, facing(CHISELED_BOOKSHELF, NORTH));
                wing.set(x, 4, 14, MARK);
                wing.set(x, 5, 14, LANTERN);
            }
            wing.set(6, 0, 12, BARREL);
            wing.set(7, 0, 12, CARTOGRAPHY_TABLE);
            wing.set(8, 0, 12, SPRUCE_PLANKS);
            wing.set(8, 1, 12, POTTED_DEAD_BUSH);
            MorrowGrove.tree(wing.at(15, 0, 20, Rotation.CLOCKWISE_90), 391 + turn.ordinal(),
                    11 + turn.ordinal(), turn == Rotation.NONE);
            wing.set(5, 0, 5, facing(DARK_OAK_STAIRS, SOUTH));
            wing.set(6, 0, 5, facing(DARK_OAK_STAIRS, SOUTH));
        }
        for (int s : new int[]{-1, 1}) {
            for (int i = 1; i <= 11; i++) {
                int h = 19 - (i - 4) * (i - 4) / 8;
                for (int z = -11; z <= 11; z++) {
                    p.set(s * i, h, z, i == 1 ? INK : Math.abs(z) == 11 || i == 11 ? JADE
                            : z % 5 == 0 ? IVORY : DAWN);
                }
                for (int z : new int[]{-9, 9}) {
                    p.set(s * i, h - 1, z, STONE);
                    p.set(s * i, h - 2, z, i == 4 ? MARK : BLUE);
                }
            }
            p.box(-10, 15, 9 * s, 10, 15, 9 * s, BRASS);
            for (int x : new int[]{-5, 0, 5}) p.pendant(x, 14, 10, 9 * s);
            p.set(2 * s, 0, 0, SEAL);
            p.set(2 * s, 1, 0, LANTERN);
            p.set(s, 0, 0, WOOD);
            p.set(s, 1, 0, s < 0 ? FLOWER_POT : WHITE_CARPET);
        }
        p.box(0, 18, -11, 0, 18, 11, BRASS);
        for (int z = -7; z <= 7; z += 7) p.set(0, 18, z, LIGHT);
        p.pendant(0, 17, 8, 0);
        p.box(-1, 0, 1, 1, 0, 5, LIGHT_GRAY_CARPET);
        // Insert the signed book through the block entity at this position after generation.
        p.set(0, 0, 0, facing(LECTERN, SOUTH));
    }
}
