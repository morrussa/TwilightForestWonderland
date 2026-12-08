package dev.twilightwonderland.guillotine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** No per-part block entities or inventory; state records its exact position in the assembly. */
public final class GuillotinePartBlock extends Block {
    public GuillotinePartBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(GuillotineStructure.FACING, Direction.NORTH)
                .setValue(GuillotineStructure.PART_INDEX, 0));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(GuillotineStructure.FACING, GuillotineStructure.PART_INDEX);
    }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return GuillotineStructure.partShape(state);
    }
    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                           InteractionHand hand, BlockHitResult hit) {
        return GuillotineStructure.interact(level, pos, player, hand);
    }
}
