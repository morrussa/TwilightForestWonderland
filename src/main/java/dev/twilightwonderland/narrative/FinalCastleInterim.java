package dev.twilightwonderland.narrative;

import dev.twilightwonderland.guillotine.GuillotineStructure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Ceremonial Final Castle sanctum replacing the upstream WIP hologram.
 * Places a complete, ready-to-use gothic guillotine at the dead centre of the pure-white gazebo,
 * framed by a stark crimson-and-blackstone processional aisle, lit crimson candle pillars,
 * wither roses, and the final folio lectern. Idempotent across intersecting structure chunks.
 */
public final class FinalCastleInterim {
    public static void place(WorldGenLevel level, BlockPos core, Direction facing, BoundingBox clip) {
        // 1. Complete, armed 5-block gothic guillotine in the centre
        GuillotineStructure.placeComplete(level, core, facing, clip);

        // 2. Dark polished-blackstone dais inlay & flush crimson processional aisle (z = -8 .. -2, x = -1 .. 1)
        for (int z = -9; z <= 3; z++) {
            for (int x = -3; x <= 3; x++) {
                boolean isCenterDais = Math.abs(x) <= 2 && Math.abs(z) <= 2;
                boolean isAisle = z <= -2 && Math.abs(x) <= 2;
                if (!isCenterDais && !isAisle) continue;
                BlockPos floorPos = at(core, facing, x, -1, z);
                if (!clip.isInside(floorPos)) continue;
                BlockState floorState;
                if (z <= -2 && Math.abs(x) <= 1) {
                    floorState = Blocks.RED_WOOL.defaultBlockState();
                } else if (Math.abs(x) == 2 || z == 2 || z == -2) {
                    floorState = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
                } else {
                    floorState = Blocks.DEEPSLATE_TILES.defaultBlockState();
                }
                level.setBlock(floorPos, floorState, 2);
            }
        }

        // 3. Crimson carpet runner leading right up to the guillotine's front step (z = -9 .. -2)
        for (int z = -9; z <= -2; z++) {
            for (int x = -1; x <= 1; x++) {
                placeIfAirOrCarpet(level, at(core, facing, x, 0, z), clip, Blocks.RED_CARPET.defaultBlockState());
            }
        }

        // 4. Four dark gothic candelabra pillars surrounding the guillotine dais
        int[][] pillarCoords = {{-3, -3}, {3, -3}, {-3, 3}, {3, 3}};
        for (int[] pc : pillarCoords) {
            int px = pc[0], pz = pc[1];
            setClipped(level, at(core, facing, px, 0, pz), clip, Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState());
            setClipped(level, at(core, facing, px, 1, pz), clip, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
            setClipped(level, at(core, facing, px, 2, pz), clip, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
            setClipped(level, at(core, facing, px, 3, pz), clip, Blocks.POLISHED_BLACKSTONE.defaultBlockState());
            setClipped(level, at(core, facing, px, 4, pz), clip, Blocks.RED_CANDLE.defaultBlockState()
                    .setValue(CandleBlock.CANDLES, 3).setValue(CandleBlock.LIT, true));
        }

        // 5. Flanking wither-rose planters & low red candles along the aisle
        int[] aisleZ = {-7, -5};
        for (int az : aisleZ) {
            for (int sx : new int[]{-3, 3}) {
                setClipped(level, at(core, facing, sx, 0, az), clip, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
                setClipped(level, at(core, facing, sx, 1, az), clip, Blocks.POTTED_WITHER_ROSE.defaultBlockState());
            }
        }
        // Symmetrical low crimson candle clusters behind the guillotine (solid full pedestal so candles sit flush)
        for (int sx : new int[]{-2, 2}) {
            setClipped(level, at(core, facing, sx, 0, 4), clip, Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState());
            setClipped(level, at(core, facing, sx, 1, 4), clip, Blocks.RED_CANDLE.defaultBlockState()
                    .setValue(CandleBlock.CANDLES, 2).setValue(CandleBlock.LIT, true));
        }

        // 6. Preserve the Final Folio Lectern ("致下一轮的你") beside the aisle, facing inward
        BlockPos book = at(core, facing, -4, 0, -3);
        if (clip.isInside(book)) {
            level.setBlock(book, Blocks.LECTERN.defaultBlockState()
                    .setValue(LecternBlock.FACING, facing.getClockWise())
                    .setValue(LecternBlock.HAS_BOOK, true), 2);
            if (level.getBlockEntity(book) instanceof LecternBlockEntity lectern) {
                lectern.setBook(WonderlandArchiveBooks.create(WonderlandArchiveBooks.Folio.GOING_TO_ALICE));
            }
        }

        BlockPos file = at(core, facing, 4, 0, -3);
        if (clip.isInside(file)) {
            level.setBlock(file, Blocks.LECTERN.defaultBlockState()
                    .setValue(LecternBlock.FACING, facing.getCounterClockWise())
                    .setValue(LecternBlock.HAS_BOOK, true), 2);
            if (level.getBlockEntity(file) instanceof LecternBlockEntity lectern) lectern.setBook(Record42.book());
        }

        // 7. Gothic blackstone archway framing the entrance (z = -10 in local core coordinates)
        for (int ey = 0; ey <= 4; ey++) {
            setClipped(level, at(core, facing, -2, ey, -10), clip,
                    ey == 0 ? Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState()
                            : Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
            setClipped(level, at(core, facing, 2, ey, -10), clip,
                    ey == 0 ? Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState()
                            : Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
        }
        setClipped(level, at(core, facing, -1, 4, -10), clip, Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS.defaultBlockState()
                .setValue(StairBlock.FACING, facing.getCounterClockWise())
                .setValue(StairBlock.HALF, Half.TOP));
        setClipped(level, at(core, facing, 1, 4, -10), clip, Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS.defaultBlockState()
                .setValue(StairBlock.FACING, facing.getClockWise())
                .setValue(StairBlock.HALF, Half.TOP));
        setClipped(level, at(core, facing, 0, 4, -10), clip, Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState());
        setClipped(level, at(core, facing, 0, 5, -10), clip, Blocks.SOUL_LANTERN.defaultBlockState());
    }

    private static BlockPos at(BlockPos core, Direction facing, int x, int y, int z) {
        return GuillotineStructure.worldPosition(core, facing, new BlockPos(x, y, z));
    }

    private static void setClipped(WorldGenLevel level, BlockPos pos, BoundingBox clip, BlockState state) {
        if (clip.isInside(pos) && !level.isOutsideBuildHeight(pos)) {
            level.setBlock(pos, state, 2);
        }
    }

    private static void placeIfAirOrCarpet(WorldGenLevel level, BlockPos pos, BoundingBox clip, BlockState state) {
        if (!clip.isInside(pos) || level.isOutsideBuildHeight(pos)) return;
        BlockState existing = level.getBlockState(pos);
        if (existing.isAir() || existing.is(Blocks.RED_CARPET)) {
            level.setBlock(pos, state, 2);
        }
    }

    private FinalCastleInterim() {}
}
