package dev.twilightwonderland.decor;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A white Wonderland rose half-drenched in wet crimson paint ("Painting the Roses Red").
 * Takes root in woodland soils as well as the cracked stone, calcite, and Ward-115 tiles
 * peeking beneath Wonderland's peeling fairytale floor.
 */
public final class PaintedRoseBlock extends FlowerBlock {
    public PaintedRoseBlock(Properties properties) {
        super(() -> MobEffects.NIGHT_VISION, 5, properties);
    }

    @Override
    protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
        return super.mayPlaceOn(state, level, pos)
                || state.is(BlockTags.DIRT)
                || state.is(Blocks.MOSS_BLOCK)
                || state.is(Blocks.CALCITE)
                || state.is(Blocks.MOSSY_COBBLESTONE)
                || state.is(WonderlandDecorContent.WARD_TILE.get());
    }
}
