package dev.twilightwonderland.item;

import dev.twilightwonderland.companion.SevenCursesWatch;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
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
 * Normal charm Curio crafted from the complete 4-piece Alice armor set:
 * "梦见仙境的爱丽丝" (Alice Dreaming of Wonderland).
 * Adds 1.5x the wearer's current absorption (extra health) as bonus damage on every attack.
 */
public final class AliceDreamCharmItem extends Item implements ICurioItem {
    public static final float ABSORPTION_DAMAGE_MULTIPLIER = 1.5F;

    public AliceDreamCharmItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.EPIC));
    }

    public static boolean isEquipped(LivingEntity entity) {
        return CuriosApi.getCuriosInventory(entity)
                .map(inv -> inv.isEquipped(WonderlandItems.ALICE_DREAM_CHARM.get()))
                .orElse(false);
    }

    /** Pure helper for damage calculation & unit tests. */
    public static float bonusDamage(float absorptionAmount) {
        return Math.max(0.0F, absorptionAmount) * ABSORPTION_DAMAGE_MULTIPLIER;
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return SevenCursesWatch.SLOT_CHARM.equals(slotContext.identifier());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.twilight_wonderland.alice_dream_charm.effect")
                .withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("tooltip.twilight_wonderland.alice_dream_charm.lore")
                .withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC));
    }
}
