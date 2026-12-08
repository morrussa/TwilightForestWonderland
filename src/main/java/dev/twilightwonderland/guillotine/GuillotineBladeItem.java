package dev.twilightwonderland.guillotine;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;

/** Sneak-use with a blade still installs it; BlockItem must not place a spare blade beside the frame. */
public final class GuillotineBladeItem extends BlockItem {
    public GuillotineBladeItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() != null
                && GuillotineStructure.findCore(context.getLevel(), context.getClickedPos()) != null)
            return GuillotineStructure.interact(context.getLevel(), context.getClickedPos(),
                    context.getPlayer(), context.getHand());
        return super.useOn(context);
    }
}
