package dev.twilightwonderland.item;

import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.IntSupplier;

public final class SenConsumableItem extends Item {
    private final boolean drink;
    private final IntSupplier senChange;

    public SenConsumableItem(Properties properties, boolean drink, IntSupplier senChange) {
        super(properties);
        this.drink = drink;
        this.senChange = senChange;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 32;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return drink ? UseAnim.DRINK : UseAnim.EAT;
    }

    @Override
    public SoundEvent getDrinkingSound() {
        return SoundEvents.GENERIC_DRINK;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (entity instanceof ServerPlayer player) {
            int before = PlayerSen.get(player);
            int delta = senChange.getAsInt();
            // During Future Rabbit meltdown, positive SEN restoration from "Eat Me" is halved.
            if (!drink && delta > 0 && CompanionVessel.record(player).rewinding()) {
                delta = Math.max(1, delta / 2);
            }
            PlayerSen.set(player, before + delta);
            if (player.connection != null) {
                int change = PlayerSen.get(player) - before;
                player.displayClientMessage(Component.translatable("message.twilight_wonderland.sen_changed",
                        PlayerSen.get(player), signed(change)), true);
            }
        }
        if (!drink) return super.finishUsingItem(stack, level, entity);

        if (entity instanceof ServerPlayer player) {
            CriteriaTriggers.CONSUME_ITEM.trigger(player, stack);
            player.awardStat(Stats.ITEM_USED.get(this));
        }
        entity.gameEvent(GameEvent.DRINK);
        if (entity instanceof Player player && player.getAbilities().instabuild) return stack;

        stack.shrink(1);
        if (stack.isEmpty()) return new ItemStack(Items.GLASS_BOTTLE);
        if (!level.isClientSide && entity instanceof Player player) {
            ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
            if (!player.getInventory().add(bottle)) player.drop(bottle, false);
        }
        return stack;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        int change = senChange.getAsInt();
        tooltip.add(Component.translatable("tooltip.twilight_wonderland.sen_change", signed(change))
                .withStyle(change < 0 ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.twilight_wonderland." + (drink ? "drink_me" : "eat_me"))
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    private static String signed(int value) {
        return value > 0 ? "+" + value : Integer.toString(value);
    }
}
