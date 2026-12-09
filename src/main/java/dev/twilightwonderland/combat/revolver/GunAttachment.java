package dev.twilightwonderland.combat.revolver;

import net.minecraft.world.item.ItemStack;

public interface GunAttachment {
    GunAttachmentSlot slot();

    default boolean fits(FirearmItem firearm, ItemStack attachment) {
        return true;
    }

    default FirearmProfile.Tuning tune(FirearmProfile.Tuning base, ItemStack attachment) {
        return base;
    }

    default double meleeBonus(ItemStack attachment) {
        return 0.0;
    }
}
