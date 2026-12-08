package dev.twilightwonderland.client.item;

import dev.twilightwonderland.item.SedativeItem;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/** One snapshot feeds hand poses and timed cues, including offhand use and interruption. */
public record MedicineUse(ItemStack stack, InteractionHand hand, boolean injection, int duration, int elapsedTicks) {
    public record Key(ItemStack stack, InteractionHand hand) {}

    public static MedicineUse capture(LocalPlayer player) {
        if (!player.isUsingItem() || !(player.getUseItem().getItem() instanceof SedativeItem medicine)) return null;
        ItemStack stack = player.getUseItem();
        InteractionHand hand = player.getUsedItemHand();
        // Do not hide vanilla hands for a stale use reference after a slot/stack change.
        if (stack != player.getItemInHand(hand) || stack.isEmpty()) return null;
        int duration = stack.getUseDuration();
        if (duration <= 0) return null;
        return new MedicineUse(stack, hand, medicine.isInjection(), duration,
                Mth.clamp(duration - player.getUseItemRemainingTicks(), 0, duration));
    }

    public Key key() { return new Key(stack, hand); }
    public float elapsed(float partialTick) { return Mth.clamp(elapsedTicks + partialTick, 0, duration); }
    public float progress(float partialTick) { return elapsed(partialTick) / duration; }
}
