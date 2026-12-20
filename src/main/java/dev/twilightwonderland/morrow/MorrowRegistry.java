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
        p.disc(-1, 6, BIRCH_PLANKS, BRASS);
        for (Rotation turn : Rotation.values()) {
            Plot wing = p.at(0, 0, 0, turn);
            wing.lamp(5, 24);
            wing.lamp(-5, 24);
            wing.lamp(16, 16);
            wing.box(7, 0, 7, 11, 0, 11, STONE);
            wing.box(8, 1, 8, 10, 13, 10, FLUTE);
            wing.column(9, 1, 12, 7, BLUE);
            wing.box(7, 13, 7, 11, 14, 11, IVORY);
            wing.box(8, 15, 8, 10, 15, 10, JADE);
            wing.set(9, 16, 9, LIGHT);
            wing.set(9, 17, 9, LIGHTNING_ROD);
            // Pigeonholes and desks face the four aisles. Avoid rows of ticking containers.
            wing.box(5, 0, 14, 14, 0, 14, WOOD);
            wing.box(5, 1, 14, 14, 3, 14, BOOKSHELF);
            wing.box(5, 4, 14, 14, 4, 14, JADE);
            for (int x : new int[]{5, 8, 11, 14}) {
                wing.column(x, 0, 3, 14, WOOD);
                wing.set(x, 2, 14, facing(CHISELED_BOOKSHELF, NORTH));
                wing.set(x, 5, 14, LANTERN);
            }
            wing.set(6, 0, 12, BARREL);
            wing.set(7, 0, 12, CARTOGRAPHY_TABLE);
            wing.set(8, 0, 12, SPRUCE_PLANKS);
            wing.set(8, 1, 12, POTTED_FERN);
            wing.set(5, 0, 5, facing(DARK_OAK_STAIRS, SOUTH));
            wing.set(6, 0, 5, facing(DARK_OAK_STAIRS, SOUTH));
        }
        for (int s : new int[]{-1, 1}) {
            for (int i = 1; i <= 11; i++) {
                int h = 19 - (i - 4) * (i - 4) / 8;
                for (int z = -11; z <= 11; z++) {
                    p.set(s * i, h, z, Math.abs(z) == 11 || i == 1 || i == 11 ? JADE
                            : z % 5 == 0 ? IVORY : LIGHT_BLUE_STAINED_GLASS);
                }
                for (int z : new int[]{-9, 9}) p.column(s * i, h - 2, h - 1, z, IVORY);
            }
            p.box(-10, 15, 9 * s, 10, 15, 9 * s, BRASS);
            for (int x : new int[]{-5, 0, 5}) p.pendant(x, 14, 10, 9 * s);
            p.set(2 * s, 0, 0, SEAL);
            p.set(2 * s, 1, 0, LANTERN);
            p.set(s, 0, 0, WOOD);
            p.set(s, 1, 0, s < 0 ? FLOWER_POT : WHITE_CARPET);
        }
        p.box(0, 18, -11, 0, 18, 11, BRASS);
        p.pendant(0, 17, 8, 0);
        p.box(-1, 0, 1, 1, 0, 5, CYAN_CARPET);
        // Insert the signed book through the block entity at this position after generation.
        p.set(0, 0, 0, facing(LECTERN, SOUTH));
    }
}
