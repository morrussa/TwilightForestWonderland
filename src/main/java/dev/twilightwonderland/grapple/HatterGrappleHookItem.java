package dev.twilightwonderland.grapple;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Mad Hatter's Seat-Pin Grappling Hook (留座针).
 * <ul>
 *   <li>Default Mode ({@link GrappleMode#SWING}): Hold Right-Click to pendulum-swing, air-strafe to carve arcs,
 *       press Space for slingshot boost, or pull straight onto ledges.</li>
 *   <li>Second Mode ({@link GrappleMode#SEAT_ANCHOR}): Separate switchable mode. Plant crimson thread on solid
 *       blocks or at feet (Sneak+Right-Click); manually adjust length with Sneak+Scroll; trigger no-look rapid
 *       pull-back with Right-Click; cut thread with Sneak+Left-Click.</li>
 * </ul>
 */
public final class HatterGrappleHookItem extends Item {
    public static final String TAG_MODE = "GrappleMode";

    public HatterGrappleHookItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.RARE));
    }

    public static GrappleMode getMode(ItemStack stack) {
        if (stack.isEmpty() || !stack.hasTag()) return GrappleMode.SWING;
        return GrappleMode.byId(stack.getTag().getString(TAG_MODE));
    }

    public static void setMode(ItemStack stack, GrappleMode mode) {
        if (stack.isEmpty()) return;
        stack.getOrCreateTag().putString(TAG_MODE, mode.id());
    }

    public static GrappleMode toggleMode(ItemStack stack) {
        GrappleMode next = getMode(stack).next();
        setMode(stack, next);
        return next;
    }

    /** Finds a held or hotbar grappling hook stack so Seat-Anchor tether and quick-grapple work seamlessly. */
    public static ItemStack findInHotbarOrHands(Player player) {
        if (player == null) return ItemStack.EMPTY;
        if (player.getMainHandItem().getItem() instanceof HatterGrappleHookItem) return player.getMainHandItem();
        if (player.getOffhandItem().getItem() instanceof HatterGrappleHookItem) return player.getOffhandItem();
        for (int i = 0; i < 9; i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.getItem() instanceof HatterGrappleHookItem) return s;
        }
        return ItemStack.EMPTY;
    }

    @Nullable
    public static InteractionHand heldHand(Player player) {
        if (player == null) return null;
        if (player.getMainHandItem().getItem() instanceof HatterGrappleHookItem) return InteractionHand.MAIN_HAND;
        if (player.getOffhandItem().getItem() instanceof HatterGrappleHookItem) return InteractionHand.OFF_HAND;
        return null;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        // Input is driven cleanly by GrappleInputHandler -> GrappleNetwork so press/hold/release timing
        // stays exact without vanilla's 4-tick right-click repeat stutter.
        return InteractionResultHolder.pass(player.getItemInHand(hand));
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        GrappleMode mode = getMode(stack);
        Component modeName = Component.translatable(mode == GrappleMode.SWING
                ? "item.twilight_wonderland.hatter_grapple_hook.mode.swing"
                : "item.twilight_wonderland.hatter_grapple_hook.mode.seat_anchor")
                .withStyle(mode == GrappleMode.SWING ? ChatFormatting.GOLD : ChatFormatting.RED);
        tooltip.add(Component.translatable("item.twilight_wonderland.hatter_grapple_hook.tooltip.mode", modeName)
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.twilight_wonderland.hatter_grapple_hook.tooltip.swing")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.twilight_wonderland.hatter_grapple_hook.tooltip.seat")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.twilight_wonderland.hatter_grapple_hook.tooltip.controls")
                .withStyle(ChatFormatting.DARK_AQUA));
        tooltip.add(Component.translatable("item.twilight_wonderland.hatter_grapple_hook.tooltip.flavor")
                .withStyle(ChatFormatting.ITALIC, ChatFormatting.LIGHT_PURPLE));
    }
}
