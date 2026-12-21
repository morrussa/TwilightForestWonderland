package dev.twilightwonderland.morrow;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import twilightforest.init.TFBlocks;

import java.util.function.BiConsumer;

import static dev.twilightwonderland.morrow.MorrowFrontier.*;
import static dev.twilightwonderland.morrow.MorrowLandmarks.*;

/** The castle's seven-wide bridges, here still serving the road between the gate and the bell. */
final class MorrowViaduct {
    static void deck(BiConsumer<BlockPos, BlockState> put, int x, int z, Span span) {
        if (span.broken()) return;
        int n = span.along(), lane = Math.abs(span.lane()), bay = Math.floorMod(n, 48);
        var p = new Plot(put, x, span.height(), z, Rotation.NONE);
        boolean blue = span.road() == Road.BLUE;
        boolean ceremonial = blue || span.road() == Road.GOLD;
        Block mark = blue ? TFBlocks.BLUE_CASTLE_RUNE_BRICK.get() : TFBlocks.YELLOW_CASTLE_RUNE_BRICK.get();
        Block rail = TFBlocks.BOLD_CASTLE_BRICK_PILLAR.get();
        if (lane == 3) {
            if (bay <= 1 || bay == 47) {
                p.column(0, -45 + 2 * Math.abs(bay == 47 ? -1 : bay), 0, 0, FLUTE);
                for (int h : new int[]{-37, -19, -4}) p.set(0, h, 0, BLUE);
            }
            p.set(0, 0, 0, rail.defaultBlockState().setValue(RotatedPillarBlock.AXIS,
                    span.eastWest() ? Direction.Axis.X : Direction.Axis.Z));
            if (bay % 12 == 0) {
                p.set(0, 1, 0, bay == 0 && ceremonial ? mark : LIGHT);
                p.set(0, 2, 0, STONE_CAP);
            }
        } else if (ceremonial) {
            if (lane == 0 && n % 12 == 0) p.set(0, -1, 0, mark);
            else if (lane == 2) p.set(0, -1, 0, n % 5 == 0 ? TFBlocks.WORN_CASTLE_BRICK.get() : IVORY);
            if (bay == 0) {
                if (lane == 2) p.column(0, 0, 7, 0, rail);
                p.set(0, 5, 0, lane == 0 ? mark : Blocks.CHISELED_QUARTZ_BLOCK);
                p.set(0, 6, 0, lane == 0 ? rail : TFBlocks.CASTLE_BRICK.get());
                if (lane == 2) p.set(0, 8, 0, LIGHT);
            }
            if (n >= 260 && n < 296 && (n - 260) % 3 == 0 && Math.max(Math.abs(x), Math.abs(z)) == n) {
                // The ascending road steps up north; the return stair faces east on the descent.
                if (blue && z == -n) p.set(0, 0, 0, facing(STONE_STEP, Direction.NORTH));
                if (!blue && x == -n) p.set(0, -1, 0, facing(STONE_STEP, Direction.EAST));
            }
        } else if (lane == 0) p.set(0, -1, 0, n % 12 == 0 ? SEAL : IVORY);
    }

    static void termini(BiConsumer<BlockPos, BlockState> put, ChunkPos chunk) {
        if (MorrowGrove.near(chunk, 0, -321, 14))
            terminal(new Plot(put, 0, 172, -321, Rotation.NONE), true);
        if (MorrowGrove.near(chunk, -321, 0, 14))
            terminal(new Plot(put, -321, 148, 0, Rotation.COUNTERCLOCKWISE_90), false);
    }

    private static void terminal(Plot p, boolean bell) {
        Block rune = bell ? TFBlocks.BLUE_CASTLE_RUNE_BRICK.get() : TFBlocks.YELLOW_CASTLE_RUNE_BRICK.get();
        p.disc(-3, 11, BLUE, INK);
        p.disc(-2, 12, STONE, IVORY);
        p.disc(-1, 13, IVORY, STONE);
        p.box(-2, -1, -12, 2, -1, 12, STONE);
        for (Rotation rot : Rotation.values()) {
            Plot q = p.at(0, 0, 0, rot);
            int h = bell ? 32 : 15;
            q.box(5, -18, 5, 7, h, 7, TFBlocks.WORN_CASTLE_BRICK.get());
            q.column(6, -22, 8, 8, FLUTE);
            q.column(8, -22, 8, 6, FLUTE);
            q.column(7, 1, h + 5, 7, TFBlocks.BOLD_CASTLE_BRICK_PILLAR.get());
            q.set(7, h + 6, 7, LIGHT);
            q.set(7, h + 7, 7, Blocks.LIGHTNING_ROD);
            for (int i = -5; i <= 5; i++) {
                int arch = 10 - i * i / 6;
                q.column(i, arch, 12, 6, STONE);
                q.set(i, arch, 7, i == 0 ? rune : IVORY);
                q.set(i, 13, 6, JADE);
                if (bell) {
                    q.column(i, 26 - i * i / 5, 28, 6, IVORY);
                    q.column(i, 29, 30, 6, BLUE);
                    if (i % 2 == 0) q.column(i, 31, 32, 6, STONE);
                }
            }
            for (int i = 3; i <= 8; i++) q.set(i, 0, 12 - (i - 3) / 2, STONE_CAP);
            q.set(6, 4, 8, rune);
            q.pendant(4, 7, 4, 6);
        }
        if (bell) {
            p.box(-6, 27, -1, 6, 28, 1, CHAR);
            p.column(0, 24, 26, 0, INK);
            for (int h = 0; h <= 6; h++) p.disc(17 + h, h < 2 ? 4 : h == 6 ? 2 : 3, Blocks.AIR, h == 0 ? GREEN : BRASS);
            p.column(0, 15, 23, 0, INK);
            p.set(0, 14, 0, BRASS);
            p.pendant(0, 13, 11, 0);
        } else {
            // A customs window, two benches, and the start of a staircase that used to lead down.
            p.box(-9, 0, -3, -6, 0, 3, WOOD);
            p.box(-9, 1, -3, -9, 3, 3, BLUE);
            p.set(-6, 1, 1, Blocks.LECTERN);
            p.set(-6, 1, -2, Blocks.LANTERN);
            for (int i = -3; i <= 3; i++) p.set(7, 0, i, facing(Blocks.SPRUCE_STAIRS, Direction.EAST));
            for (int i = 0; i < 12; i++) p.set(0, -1, i, i % 3 == 0 ? rune : IVORY);
        }
    }

    private MorrowViaduct() {}
}
