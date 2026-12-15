package dev.twilightwonderland.worldgen;

import net.minecraft.world.level.block.AbstractGlassBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/** Leaded gothic tower glass tinted by Twilight/Scepter hue (0=twilight, 1=violet, 2=cyan, 3=crimson, 4=gold). */
public final class ScepterStainedGlassBlock extends AbstractGlassBlock {
    public static final IntegerProperty TINT = IntegerProperty.create("tint", 0, 4);

    public ScepterStainedGlassBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(TINT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TINT);
    }
}
