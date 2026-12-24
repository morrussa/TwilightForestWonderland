package dev.twilightwonderland.decor;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Each outside corner supplies one leg. The whole top supports candles, cake and other mods' decorations. */
public final class TeaTableBlock extends Block {
    private static final VoxelShape TOP = box(0, 12, 0, 16, 16, 16);

    TeaTableBlock() {
        super(Properties.of().mapColor(MapColor.WOOD).strength(1.5F).sound(SoundType.WOOD).noOcclusion());
        BlockState state = stateDefinition.any();
        for (Direction side : Direction.Plane.HORIZONTAL) state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), false);
        registerDefaultState(state);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        for (Direction side : Direction.Plane.HORIZONTAL) builder.add(PipeBlock.PROPERTY_BY_DIRECTION.get(side));
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var state = defaultBlockState();
        for (var face : Direction.Plane.HORIZONTAL)
            state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face),
                    context.getLevel().getBlockState(context.getClickedPos().relative(face)).is(this));
        return state;
    }

    @Override public BlockState updateShape(BlockState state, Direction side, BlockState next, LevelAccessor level,
                                            BlockPos pos, BlockPos neighbor) {
        return side.getAxis().isHorizontal() ? state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), next.is(this)) : state;
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return TOP;
    }
}
