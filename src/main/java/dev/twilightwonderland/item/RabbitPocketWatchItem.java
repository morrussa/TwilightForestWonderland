package dev.twilightwonderland.item;

import dev.twilightwonderland.client.companion.ClientCompanionState;
import dev.twilightwonderland.client.companion.PocketWatchDragHandler;
import dev.twilightwonderland.config.WonderlandConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.List;

/**
 * White Rabbit's Pocket Watch ("白兔怀表"):
 * - Gifted automatically upon reaching the calibration threshold, and permanently craftable afterward.
 * - Hold Right-Click & drag aim to project a 3D clockwork tether & landing reticle;
 *   release to actively teleport (or manifest) the White Rabbit to that exact location.
 */
public final class RabbitPocketWatchItem extends Item {
    public static final double MAX_RANGE = 32.0;
    public static final int COOLDOWN_TICKS = 30;

    public RabbitPocketWatchItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.RARE).fireResistant());
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 72000;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> PocketWatchDragHandler.beginDrag(player));
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeCharged) {
        if (level.isClientSide && entity instanceof Player player) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> PocketWatchDragHandler.finishDrag(player));
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.twilight_wonderland.rabbit_pocket_watch.desc")
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.twilight_wonderland.rabbit_pocket_watch.controls")
                .withStyle(ChatFormatting.AQUA));
        if (level != null && level.isClientSide) {
            boolean unlocked = ClientCompanionState.isPocketWatchUnlocked();
            lines.add(Component.translatable(unlocked
                            ? "tooltip.twilight_wonderland.rabbit_pocket_watch.craft_unlocked"
                            : "tooltip.twilight_wonderland.rabbit_pocket_watch.craft_locked",
                    WonderlandConfig.COMPANION_TELEPORT_WATCH_BOND.get())
                    .withStyle(unlocked ? ChatFormatting.GOLD : ChatFormatting.DARK_GRAY));
        }
    }
}
