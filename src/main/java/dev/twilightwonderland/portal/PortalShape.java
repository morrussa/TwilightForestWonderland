package dev.twilightwonderland.portal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import twilightforest.block.TFPortalBlock;
import twilightforest.data.tags.BlockTagGenerator;

import java.util.Optional;

public record PortalShape(BlockPos origin) {
    public static final int WIDTH = 4;

    public static Optional<PortalShape> find(Level level, BlockPos touched) {
        for (int dx = 0; dx < WIDTH; dx++) {
            for (int dz = 0; dz < WIDTH; dz++) {
                PortalShape shape = new PortalShape(touched.offset(-dx, 0, -dz));
                if (shape.validPool(level)) return Optional.of(shape);
            }
        }
        return Optional.empty();
    }

    public boolean validPool(Level level) {
        if (!level.hasChunkAt(origin.offset(-1, 0, -1)) || !level.hasChunkAt(origin.offset(WIDTH, 0, WIDTH)))
            return false;
        for (int x = -1; x <= WIDTH; x++) {
            for (int z = -1; z <= WIDTH; z++) {
                BlockPos pos = origin.offset(x, 0, z);
                BlockState state = level.getBlockState(pos);
                if (isEdge(x, z)) {
                    if (!state.is(BlockTagGenerator.PORTAL_EDGE)
                            || !level.getBlockState(pos.above()).is(BlockTags.FLOWERS)) return false;
                } else if (!state.is(Blocks.WATER) || !state.getFluidState().isSource()
                        || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
                    return false;
                }
            }
        }
        return true;
    }

    public void open(Level level, PortalKind kind) {
        fill(level, kind.state());
    }

    public void fill(Level level, BlockState portal) {
        for (int x = 0; x < WIDTH; x++) {
            for (int z = 0; z < WIDTH; z++) level.setBlock(origin.offset(x, 0, z), portal, 2);
        }
        for (int x = 0; x < WIDTH; x++) {
            for (int z = 0; z < WIDTH; z++) level.updateNeighborsAt(origin.offset(x, 0, z), portal.getBlock());
        }
    }

    public static boolean canPlaceReturn(Level level, BlockPos origin, boolean requireDirt) {
        for (int x = -1; x <= WIDTH; x++) {
            for (int z = -1; z <= WIDTH; z++) {
                BlockPos ground = origin.offset(x, 0, z);
                BlockState state = level.getBlockState(ground);
                if (requireDirt ? !state.is(BlockTags.DIRT) : !state.isFaceSturdy(level, ground, Direction.UP))
                    return false;
                for (int y = 1; y <= 4; y++) {
                    if (!level.getBlockState(ground.above(y)).canBeReplaced()) return false;
                }
            }
        }
        return true;
    }

    public static BlockPos createReturn(Level level, BlockPos origin, PortalKind kind, boolean locked) {
        for (int x = -1; x <= WIDTH; x++) {
            for (int z = -1; z <= WIDTH; z++) {
                BlockPos ground = origin.offset(x, 0, z);
                level.setBlock(ground.below(), Blocks.DIRT.defaultBlockState(), 2);
                for (int y = 1; y <= 4; y++) level.setBlock(ground.above(y), Blocks.AIR.defaultBlockState(), 2);
                if (isEdge(x, z)) {
                    level.setBlock(ground, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                    level.setBlock(ground.above(), Blocks.WHITE_TULIP.defaultBlockState(), 2);
                }
            }
        }
        new PortalShape(origin).fill(level, kind.state().setValue(TFPortalBlock.DISALLOW_RETURN, locked));
        return origin;
    }

    private static boolean isEdge(int x, int z) {
        return x == -1 || z == -1 || x == WIDTH || z == WIDTH;
    }
}
