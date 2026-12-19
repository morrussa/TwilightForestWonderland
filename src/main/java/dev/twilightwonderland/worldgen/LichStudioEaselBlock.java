package dev.twilightwonderland.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Painter's studio easel at the top of the Lich Tower.
 *
 * <ul>
 *   <li>{@link Stage#UPRIGHT_PAINTING}: stands upright while the dormant Painter works at it; the canvas
 *       is obscured/unfinished so the reveal is never spoiled early.</li>
 *   <li>{@link Stage#TOPPLED}: knocked onto the floor during the lights-out transformation into the Beast Lich.</li>
 *   <li>{@link Stage#REVEALED}: righted after the Lich's death as the Painter kneels and dissolves, revealing
 *       the painting of the blue-and-white dressed girl sitting on the Naga's back — with zero lore text.</li>
 * </ul>
 */
public final class LichStudioEaselBlock extends Block {
    public enum Stage implements StringRepresentable {
        UPRIGHT_PAINTING("upright_painting"),
        TOPPLED("toppled"),
        REVEALED("revealed");

        private final String serialized;

        Stage(String serialized) {
            this.serialized = serialized;
        }

        @Override
        public String getSerializedName() {
            return serialized;
        }
    }

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<Stage> STAGE = EnumProperty.create("stage", Stage.class);

    private static final VoxelShape UPRIGHT_SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 24.0, 14.0);
    private static final VoxelShape TOPPLED_SHAPE = Block.box(1.5, 0.0, 0.5, 14.5, 3.0, 15.5);

    public LichStudioEaselBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.EAST)
                .setValue(STAGE, Stage.UPRIGHT_PAINTING));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, STAGE);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(STAGE) == Stage.TOPPLED ? TOPPLED_SHAPE : UPRIGHT_SHAPE;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(STAGE) == Stage.TOPPLED ? Shapes.empty() : Block.box(3.0, 0.0, 3.0, 13.0, 16.0, 13.0);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
}
