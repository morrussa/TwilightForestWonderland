package dev.twilightwonderland.item;

import dev.twilightwonderland.scale.PlayerScaleState;
import dev.twilightwonderland.scale.PlayerScaleSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Alice-in-Wonderland Twin Mushroom Curio (necklace slot):
 * Right-click a red mushroom to grow larger (+50%/+80% max HP);
 * right-click a brown or mushgloom mushroom to shrink smaller (-45%/-60% max HP).
 */
public final class MushroomCharmItem extends Item implements ICurioItem {
    public MushroomCharmItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return PlayerScaleSystem.SLOT_NECKLACE.equals(slotContext.identifier());
    }

    @Override
    public void onUnequip(SlotContext slotContext, ItemStack newStack, ItemStack stack) {
        if (slotContext.entity() instanceof ServerPlayer player) {
            PlayerScaleSystem.onCharmUnequipped(player);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.twilight_wonderland.mushroom_charm.1")
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.twilight_wonderland.mushroom_charm.2")
                .withStyle(ChatFormatting.RED));
        lines.add(Component.translatable("tooltip.twilight_wonderland.mushroom_charm.3")
                .withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("tooltip.twilight_wonderland.mushroom_charm.4")
                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));

        CompoundTag mirror = stack.getTagElement(PlayerScaleSystem.CHARM_MIRROR_TAG);
        if (mirror != null) {
            int tier = mirror.getInt("Tier");
            int rem = mirror.getInt("Remaining");
            int cd = mirror.getInt("Cooldown");
            if (tier != 0 && rem > 0) {
                int pct = Math.round(PlayerScaleState.scaleForTier(tier) * 100.0F);
                int sec = Math.max(1, (rem + 19) / 20);
                lines.add(Component.translatable("tooltip.twilight_wonderland.mushroom_charm.active", pct, sec)
                        .withStyle(tier > 0 ? ChatFormatting.GOLD : ChatFormatting.LIGHT_PURPLE));
            } else if (cd > 0) {
                int sec = Math.max(1, (cd + 19) / 20);
                lines.add(Component.translatable("tooltip.twilight_wonderland.mushroom_charm.cooldown", sec)
                        .withStyle(ChatFormatting.GRAY));
            }
        }
    }
}
