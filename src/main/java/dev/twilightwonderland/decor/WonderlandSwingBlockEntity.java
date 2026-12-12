package dev.twilightwonderland.decor;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Block entity backing {@link WonderlandSwingBlock} for custom voxel chain/plank rendering
 * and expanded render bounding boxes so overhead chains stay visible when looking upward.
 */
public final class WonderlandSwingBlockEntity extends BlockEntity {
    public static final int MIN_BEAM_HEIGHT = 1;
    public static final int MAX_BEAM_HEIGHT = 6;
    public static final int DEFAULT_BEAM_HEIGHT = 3;

    public WonderlandSwingBlockEntity(BlockPos pos, BlockState state) {
        super(WonderlandDecorContent.SWING_ENTITY.get(), pos, state);
    }

    /**
     * Scans upward 1..6 blocks for the underside of an overhead timber crossbeam or ceiling.
     * Returns the exact vertical distance in blocks from this swing block's bottom to the beam underside.
     */
    public static int findBeamHeight(BlockGetter level, BlockPos pos) {
        for (int dy = MIN_BEAM_HEIGHT; dy <= MAX_BEAM_HEIGHT; dy++) {
            BlockPos candidate = pos.above(dy);
            BlockState state = level.getBlockState(candidate);
            if (state.isAir()) continue;
            if (state.isFaceSturdy(level, candidate, Direction.DOWN)
                    || state.is(BlockTags.LOGS)
                    || state.is(BlockTags.PLANKS)
                    || state.is(BlockTags.FENCES)
                    || state.is(BlockTags.SLABS)) {
                return dy;
            }
        }
        return DEFAULT_BEAM_HEIGHT;
    }

    public int beamHeight() {
        return level != null ? findBeamHeight(level, worldPosition) : DEFAULT_BEAM_HEIGHT;
    }

    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(
                worldPosition.getX() - 1.5D, worldPosition.getY() - 0.5D, worldPosition.getZ() - 1.5D,
                worldPosition.getX() + 2.5D, worldPosition.getY() + MAX_BEAM_HEIGHT + 1.0D, worldPosition.getZ() + 2.5D);
    }
}
