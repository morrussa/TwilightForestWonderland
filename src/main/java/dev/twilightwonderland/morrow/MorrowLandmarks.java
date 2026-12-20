package dev.twilightwonderland.morrow;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;

import java.util.function.BiConsumer;

/** Stateless, chunk-order independent. Local (0,0,0) is the first air block of the plaza. */
public final class MorrowLandmarks {
    public static void build(BiConsumer<BlockPos, BlockState> put, int district, int cx, int y, int cz) {
        Plot p = new Plot(put, cx, y, cz, Rotation.NONE);
        switch (district) {
            case 0 -> MorrowQuarter.build(p);
            case 1 -> MorrowBelfry.build(p);
            case 2 -> MorrowCourt.build(p);
            case 3 -> MorrowPlayground.build(p);
            case 4 -> MorrowRegistry.build(p);
        }
    }

    static final Block IVORY = Blocks.SMOOTH_QUARTZ, STONE = Blocks.QUARTZ_BRICKS,
            FLUTE = Blocks.QUARTZ_PILLAR, SEAL = Blocks.CHISELED_QUARTZ_BLOCK,
            JADE = Blocks.WAXED_OXIDIZED_CUT_COPPER, GREEN = Blocks.WAXED_WEATHERED_CUT_COPPER,
            BRASS = Blocks.WAXED_EXPOSED_CUT_COPPER, INK = Blocks.DEEPSLATE_TILES,
            BLUE = Blocks.CYAN_TERRACOTTA, LIGHT = Blocks.SEA_LANTERN, WOOD = Blocks.DARK_OAK_PLANKS;

    static BlockState facing(Block b, Direction dir) {
        return b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, dir);
    }

    static BlockState bracket(Block b, Direction dir) {
        return facing(b, dir).setValue(StairBlock.HALF, Half.TOP);
    }

    static int radial(int x, int z) {
        return (int) Math.round(Math.hypot(x, z));
    }

    static final class Plot {
        private final BiConsumer<BlockPos, BlockState> put;
        private final int cx, base, cz;
        private final Rotation rotation;

        Plot(BiConsumer<BlockPos, BlockState> put, int cx, int base, int cz, Rotation rotation) {
            this.put = put;
            this.cx = cx;
            this.base = base;
            this.cz = cz;
            this.rotation = rotation;
        }

        Plot at(int x, int h, int z, Rotation turn) {
            BlockPos pos = pos(x, h, z);
            return new Plot(put, pos.getX(), pos.getY(), pos.getZ(), rotation.getRotated(turn));
        }

        private BlockPos pos(int x, int h, int z) {
            return switch (rotation) {
                case NONE -> new BlockPos(cx + x, base + h, cz + z);
                case CLOCKWISE_90 -> new BlockPos(cx - z, base + h, cz + x);
                case CLOCKWISE_180 -> new BlockPos(cx - x, base + h, cz - z);
                case COUNTERCLOCKWISE_90 -> new BlockPos(cx + z, base + h, cz - x);
            };
        }

        void set(int x, int h, int z, BlockState state) {
            put.accept(pos(x, h, z), rotation == Rotation.NONE ? state : state.rotate(rotation));
        }

        void set(int x, int h, int z, Block block) {
            set(x, h, z, block.defaultBlockState());
        }

        void box(int x0, int h0, int z0, int x1, int h1, int z1, Block block) {
            for (int x = x0; x <= x1; x++)
                for (int z = z0; z <= z1; z++)
                    column(x, h0, h1, z, block);
        }

        void column(int x, int h0, int h1, int z, Block block) {
            for (int h = h0; h <= h1; h++) set(x, h, z, block);
        }

        void disc(int h, int radius, Block fill, Block rim) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    int r = radial(x, z);
                    if (r <= radius) set(x, h, z, r == radius ? rim : fill);
                }
            }
        }

        void pendant(int x, int top, int bottom, int z) {
            column(x, bottom + 1, top, z, Blocks.CHAIN);
            set(x, bottom, z, Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
        }

        void lamp(int x, int z) {
            set(x, 0, z, SEAL);
            column(x, 1, 3, z, Blocks.DARK_OAK_FENCE);
            set(x, 4, z, LIGHT);
            set(x, 5, z, Blocks.WAXED_OXIDIZED_CUT_COPPER_SLAB);
        }

        // All four approaches reach a common plaza. Leave the arrival pad to the portal generator.
        void avenues(int start) {
            for (Rotation turn : Rotation.values()) {
                Plot side = at(0, 0, 0, turn);
                for (int z = start; z <= 33; z++) {
                    for (int x = -3; x <= 3; x++) {
                        side.set(x, -1, z, Math.abs(x) == 3 ? (z % 6 == 0 ? LIGHT : BLUE)
                                : x == 0 && z % 6 == 0 ? SEAL : STONE);
                    }
                }
            }
        }
    }

    private MorrowLandmarks() {}
}
