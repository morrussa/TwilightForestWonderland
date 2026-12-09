package dev.twilightwonderland.combat.revolver;

import com.google.common.collect.Multimap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class ScalpelItem extends WeaponItem implements GunAttachment {
    private static final Multimap<Attribute, AttributeModifier> MODIFIERS = meleeModifiers(1.0, -2.0);

    @Override
    public GunAttachmentSlot slot() {
        return GunAttachmentSlot.UNDERBARREL;
    }

    @Override
    public double meleeBonus(ItemStack attachment) {
        return 1.0;
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        return slot == EquipmentSlot.MAINHAND ? MODIFIERS : super.getDefaultAttributeModifiers(slot);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.twilight_wonderland.scalpel").withStyle(ChatFormatting.GRAY));
    }
}
