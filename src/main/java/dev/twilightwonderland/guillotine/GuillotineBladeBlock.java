package dev.twilightwonderland.guillotine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

public final class GuillotineBladeBlock extends Block {
    public static final BooleanProperty MOUNTED = BooleanProperty.create("mounted");

    public GuillotineBladeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(GuillotineStructure.FACING, Direction.NORTH)
                .setValue(MOUNTED, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(GuillotineStructure.FACING, MOUNTED);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(GuillotineStructure.FACING, context.getHorizontalDirection().getOpposite());
    }
    @Override public RenderShape getRenderShape(BlockState state) {
        return state.getValue(MOUNTED) ? RenderShape.INVISIBLE : RenderShape.MODEL;
    }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return GuillotineStructure.rotateShape(Block.box(0, 0, 5, 16, 16, 11), state.getValue(GuillotineStructure.FACING));
    }
    @Override public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        // Single path for mining/explosion drops. onRemove never emits items.
        return List.of(new ItemStack(GuillotineContent.BLADE_ITEM.get()));
    }
    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                           InteractionHand hand, BlockHitResult hit) {
        return state.getValue(MOUNTED) ? GuillotineStructure.interact(level, pos, player, hand) : InteractionResult.PASS;
    }
    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        super.onRemove(state, level, pos, replacement, moving);
        if (!level.isClientSide && state.getValue(MOUNTED) && !replacement.is(this)) {
            BlockPos core = pos.below(3);
            if (level.hasChunkAt(core) && level.getBlockState(core).is(GuillotineContent.FRAME.get()))
                level.scheduleTick(core, GuillotineContent.FRAME.get(), 1);
        }
    }
}
