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

    // Resolved on first generation, never during registration of the generator codec.
    static final Block IVORY = MorrowBlocks.IVORY_STONE.get(), STONE = MorrowBlocks.IVORY_BRICKS.get(),
            FLUTE = MorrowBlocks.FLUTED_PILLAR.get(), SEAL = MorrowBlocks.BROKEN_CREST.get(),
            JADE = MorrowBlocks.FADED_COPPER_TILES.get(), GREEN = MorrowBlocks.VERDIGRIS.get(),
            BRASS = MorrowBlocks.BRASS.get(), MARK = MorrowBlocks.DIAL_BRICKS.get(),
            INK = MorrowBlocks.INKSTONE.get(), BLUE = MorrowBlocks.TIMEKEEPER_TILES.get(),
            LIGHT = MorrowBlocks.LAMP.get(), DAWN = MorrowBlocks.GLASS.get(), WOOD = MorrowBlocks.PALE_PLANKS.get(),
            CHAR = MorrowBlocks.CHARRED_LOG.get(), ASH = MorrowBlocks.ASH.get(),
            LEAF = MorrowBlocks.ASHEN_LEAVES.get(), GRASS = MorrowBlocks.DRY_GRASS.get(),
            STONE_STEP = MorrowBlocks.IVORY_BRICK_STAIRS.get(), STONE_CAP = MorrowBlocks.IVORY_BRICK_SLAB.get(),
            JADE_STEP = MorrowBlocks.FADED_COPPER_TILE_STAIRS.get(), JADE_CAP = MorrowBlocks.FADED_COPPER_TILE_SLAB.get(),
            BLUE_STEP = MorrowBlocks.TIMEKEEPER_TILE_STAIRS.get(), BLUE_CAP = MorrowBlocks.TIMEKEEPER_TILE_SLAB.get();

    static BlockState facing(Block b, Direction dir) {
        return b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, dir);
    }

    static BlockState bracket(Block b, Direction dir) {
        return facing(b, dir).setValue(StairBlock.HALF, Half.TOP);
    }

    static BlockState beam(Direction.Axis axis) {
        return CHAR.defaultBlockState().setValue(BlockStateProperties.AXIS, axis);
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
            set(x, 0, z, BLUE);
            column(x, 1, 3, z, Blocks.NETHER_BRICK_FENCE);
            set(x, 4, z, LIGHT);
            set(x, 5, z, JADE_CAP);
        }

        // All four approaches reach a common plaza. Leave the arrival pad to the portal generator.
        void avenues(int start) {
            for (Rotation turn : Rotation.values()) {
                Plot side = at(0, 0, 0, turn);
                for (int z = start; z <= 33; z++) {
                    for (int x = -3; x <= 3; x++) {
                        BlockPos at = side.pos(x, -1, z);
                        side.set(x, -1, z, paving(Math.abs(x), z, at.getX(), at.getZ()));
                    }
                }
            }
        }
    }

    // Her front door, the bakery window, then the west bridge and the stairs beside the swings.
    // This is a worn strip in the paving, not a quest marker. It never crosses the stalk.
    static boolean wayHome(int x, int z) {
        return x == -9 && z >= -6 && z <= -3
                || z == -3 && x >= -9 && x <= 4
                || x == 4 && z >= -9 && z <= -3
                || x == 3 && z >= -9 && z <= 1
                || z == 1 && x >= -147 && x <= 3
                || x == -147 && z >= 1 && z <= 15;
    }

    // One long count = six bays. Keep the centre walk flat, including the expansion joints.
    static Block paving(int lane, int along, int x, int z) {
        if (lane == 3 && along % 14 == 0) return MARK;
        if (lane == 0 && along % 42 == 0) return SEAL;
        double ash = Archipelago.field(42, x, z, 5) + Archipelago.field(27, x, z, 2) * .4;
        if (lane > 0 && ash > .57 - lane * .085) return ASH;
        if (lane == 3) return ash < -.41 ? STONE : BLUE;
        if (lane == 2) return ash < -.6 ? GREEN : IVORY;
        if (lane > 0 && ash < -.38) return Blocks.CALCITE;
        return STONE;
    }

    private MorrowLandmarks() {}
}
