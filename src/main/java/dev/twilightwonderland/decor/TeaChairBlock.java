package dev.twilightwonderland.decor;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class TeaChairBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final BooleanProperty GUEST = BooleanProperty.create("guest");
    public static final BooleanProperty CUSHION = BooleanProperty.create("cushion");
    private static final VoxelShape SEAT = box(1, 0, 1, 15, 8, 15);

    TeaChairBlock() {
        super(Properties.of().mapColor(MapColor.WOOD).strength(1.5F).sound(SoundType.WOOD)
                .noOcclusion().pushReaction(PushReaction.DESTROY));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)
                .setValue(GUEST, false).setValue(CUSHION, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, GUEST, CUSHION);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }
    @Override public BlockState rotate(BlockState state, Rotation r) { return state.setValue(FACING, r.rotate(state.getValue(FACING))); }
    @Override public BlockState mirror(BlockState state, Mirror m) { return state.rotate(m.getRotation(state.getValue(FACING))); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new TeaSetting(pos, state); }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.or(SEAT, switch (state.getValue(FACING)) {
            case NORTH -> box(1, 8, 13, 15, 24, 15);
            case SOUTH -> box(1, 8, 1, 15, 24, 3);
            case WEST -> box(13, 8, 1, 15, 24, 15);
            default -> box(1, 8, 1, 3, 24, 15);
        });
    }
    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                           InteractionHand hand, BlockHitResult hit) {
        if (player.isSpectator() || player.isPassenger() || player.isShiftKeyDown()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        var stack = player.getItemInHand(hand);
        if (player.mayBuild() && stack.is(Items.GOLD_NUGGET) && !state.getValue(GUEST)) {
            level.setBlockAndUpdate(pos, state.setValue(GUEST, true));
            if (!player.getAbilities().instabuild) stack.shrink(1);
        } else TeaSeat.sit(player, pos);
        return InteractionResult.CONSUME;
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!level.isClientSide && !state.is(next.getBlock())) {
            for (var seat : TeaSeat.occupants(level, pos)) seat.discard();
        }
        super.onRemove(state, level, pos, next, moving);
    }
}
