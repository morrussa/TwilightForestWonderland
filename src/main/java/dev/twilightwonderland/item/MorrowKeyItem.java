package dev.twilightwonderland.item;

import dev.twilightwonderland.morrow.MorrowTravel;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;

import java.util.List;

/** The key turns in empty air. Flying through the ceiling never triggers travel. */
public final class MorrowKeyItem extends Item {
    public MorrowKeyItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.RARE));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, net.minecraft.world.entity.player.Player user,
                                                   InteractionHand hand) {
        ItemStack stack = user.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.success(stack);
        if (!(user instanceof ServerPlayer player) || !MorrowTravel.enterWithKey(player, hand)) {
            return InteractionResultHolder.fail(stack);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        return player == null ? InteractionResult.PASS : use(context.getLevel(), player, context.getHand()).getResult();
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> lines,
                                net.minecraft.world.item.TooltipFlag flags) {
        lines.add(Component.translatable("tooltip.twilight_wonderland.morrow_key.use")
                .withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("tooltip.twilight_wonderland.morrow_key.limit")
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.twilight_wonderland.morrow_key.spare")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
