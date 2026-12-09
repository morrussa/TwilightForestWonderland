package dev.twilightwonderland.combat.revolver;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public final class GunAttachments {
    private static final String ATTACHMENTS = "Attachments";

    public static List<GunAttachmentSlot> slots(ItemStack gun) {
        return gun.getItem() instanceof FirearmItem firearm ? firearm.profile().slots() : List.of();
    }

    public static boolean fits(ItemStack gun, GunAttachmentSlot slot, ItemStack candidate) {
        return gun.getItem() instanceof FirearmItem firearm && firearm.profile().slots().contains(slot)
                && candidate.getItem() instanceof GunAttachment attachment && attachment.slot() == slot
                && attachment.fits(firearm, candidate);
    }

    public static ItemStack get(ItemStack gun, GunAttachmentSlot slot) {
        CompoundTag contents = gun.getTagElement(ATTACHMENTS);
        if (contents == null || !contents.contains(slot.id(), Tag.TAG_COMPOUND)) return ItemStack.EMPTY;
        ItemStack attachment = ItemStack.of(contents.getCompound(slot.id()));
        return fits(gun, slot, attachment) ? attachment.copyWithCount(1) : ItemStack.EMPTY;
    }

    public static void set(ItemStack gun, GunAttachmentSlot slot, ItemStack attachment) {
        if (attachment.isEmpty()) {
            CompoundTag contents = gun.getTagElement(ATTACHMENTS);
            if (contents == null) return;
            contents.remove(slot.id());
            if (contents.isEmpty()) gun.removeTagKey(ATTACHMENTS);
        } else if (fits(gun, slot, attachment)) {
            gun.getOrCreateTagElement(ATTACHMENTS).put(slot.id(), attachment.copyWithCount(1).save(new CompoundTag()));
        }
    }

    private GunAttachments() {}
}
