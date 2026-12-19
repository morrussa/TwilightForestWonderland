package dev.twilightwonderland.dealer;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.messenger.MessengerEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class InvitationItem extends Item {
    public InvitationItem() { super(new Properties().stacksTo(16)); }

    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Dealer.text("setup"));
        lines.add(Dealer.text("seat"));
    }

    // Cartography tables consume use before normal Item.useOn.
    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos table = context.getClickedPos();
        if (!level.getBlockState(table).is(Blocks.CARTOGRAPHY_TABLE)) return InteractionResult.PASS;
        if (!(context.getPlayer() instanceof ServerPlayer player)) return InteractionResult.SUCCESS;
        Direction forward = player.getDirection();
        BlockPos chair = table.relative(forward);
        String error = null;
        if (!WonderlandLevels.isWonderland(level) || !candles(level, table, forward)) error = "setup";
        else if (!level.getBlockState(chair.below()).isFaceSturdy(level, chair.below(), Direction.UP)
                || !level.noCollision(new AABB(chair).expandTowards(0, 2, 0).deflate(.01))
                || !level.isEmptyBlock(table.above()) || !level.isEmptyBlock(table.above(2))
                || player.distanceToSqr(Vec3.atBottomCenterOf(chair)) < 4
                || player.distanceToSqr(Vec3.atBottomCenterOf(chair)) > 36) error = "seat";
        else if (Dealer.occupied(player) || !level.getEntitiesOfClass(Dealer.class, new AABB(table).inflate(12)).isEmpty()) error = "busy";
        if (error != null) {
            player.displayClientMessage(Dealer.text(error), true);
            return InteractionResult.FAIL;
        }
        Dealer dealer = new Dealer(MessengerEntities.DEALER.get(), level);
        dealer.seat(player, table, forward);
        if (!level.addFreshEntity(dealer)) return InteractionResult.FAIL;
        if (!player.isCreative()) stack.shrink(1);
        dealer.arrive(player);
        return InteractionResult.CONSUME;
    }

    static BlockPos candle(BlockPos table, Direction forward, int index) {
        return table.relative(forward.getClockWise(), index < 3 ? -1 : 1)
                .relative(forward, index < 3 ? index - 1 : 4 - index);
    }

    private static boolean candles(Level level, BlockPos table, Direction forward) {
        for (int i = 0; i < 6; i++) {
            var state = level.getBlockState(candle(table, forward, i));
            if (!(state.getBlock() instanceof CandleBlock) || !state.getValue(CandleBlock.LIT)
                    || state.getValue(CandleBlock.CANDLES) != 1) return false;
        }
        return true;
    }
}
