package dev.twilightwonderland.lake;

import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Zero-Hour Ballast Charm ("零时压舱石"):
 * Charm Curio recovered from the deepest Sunken Ward-115 Sanctum and Lighthouse Crypt.
 * - Right-click in hand to toggle Madness Anchor (ON/OFF): when worn & ON, holds SEN at or below 25
 *   to reliably activate Seven Curses Watch Stage I damage reduction and low-SEN combat synergies,
 *   while suppressing food aversion and dampening visual distortion.
 * - Underwater: holding sneak anchors the diver cleanly to the seabed with steady stride.
 */
public final class AbyssalAnchorCharmItem extends Item implements ICurioItem {
    public static final int ANCHORED_SEN_CEILING = 25;
    private static final String ANCHOR_ACTIVE_TAG = "AnchorActive";

    public AbyssalAnchorCharmItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.EPIC));
    }

    public static boolean isAnchorEnabled(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(ANCHOR_ACTIVE_TAG) || tag.getBoolean(ANCHOR_ACTIVE_TAG);
    }

    public static void setAnchorEnabled(ItemStack stack, boolean enabled) {
        stack.getOrCreateTag().putBoolean(ANCHOR_ACTIVE_TAG, enabled);
    }

    public static boolean isEquipped(@Nullable LivingEntity entity) {
        if (entity == null) return false;
        return CuriosApi.getCuriosInventory(entity)
                .map(inv -> inv.isEquipped(WonderlandLakeContent.ABYSSAL_ANCHOR_CHARM.get()))
                .orElse(false);
    }

    public static boolean isEquippedWithAnchorActive(@Nullable LivingEntity entity) {
        if (entity == null) return false;
        return CuriosApi.getCuriosInventory(entity)
                .map(inv -> inv.findFirstCurio(WonderlandLakeContent.ABYSSAL_ANCHOR_CHARM.get())
                        .map(slot -> isAnchorEnabled(slot.stack()))
                        .orElse(false))
                .orElse(false);
    }

    public static void tickAnchor(ServerPlayer player) {
        if (!player.isAlive() || player.tickCount % 20 != 10) return;
        if (!isEquippedWithAnchorActive(player)) return;
        int sen = PlayerSen.get(player);
        if (sen > ANCHORED_SEN_CEILING) {
            PlayerSen.set(player, ANCHORED_SEN_CEILING);
        }
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            boolean next = !isAnchorEnabled(stack);
            if (!level.isClientSide) {
                setAnchorEnabled(stack, next);
                player.playNotifySound(SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.7F, next ? 0.75F : 1.25F);
                player.displayClientMessage(Component.translatable(
                        next ? "message.twilight_wonderland.abyssal_anchor.enabled"
                                : "message.twilight_wonderland.abyssal_anchor.disabled")
                        .withStyle(next ? ChatFormatting.DARK_PURPLE : ChatFormatting.GRAY), true);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return super.use(level, player, hand);
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return SevenCursesWatch.SLOT_CHARM.equals(slotContext.identifier());
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return isAnchorEnabled(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        boolean active = isAnchorEnabled(stack);
        lines.add(Component.translatable(
                active ? "tooltip.twilight_wonderland.abyssal_anchor.state_on"
                        : "tooltip.twilight_wonderland.abyssal_anchor.state_off")
                .withStyle(active ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.twilight_wonderland.abyssal_anchor.1").withStyle(ChatFormatting.DARK_PURPLE));
        lines.add(Component.translatable("tooltip.twilight_wonderland.abyssal_anchor.2").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("tooltip.twilight_wonderland.abyssal_anchor.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
