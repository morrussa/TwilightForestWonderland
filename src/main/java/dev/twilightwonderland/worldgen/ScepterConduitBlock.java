package dev.twilightwonderland.worldgen;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/** Floor/wall runic conduit linking puzzle wings visually into each storey's Scepter Seal. */
public final class ScepterConduitBlock extends Block {
    public static final IntegerProperty TIER = IntegerProperty.create("tier", 0, 3);
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    public ScepterConduitBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(TIER, 0).setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TIER, LIT);
    }
}
