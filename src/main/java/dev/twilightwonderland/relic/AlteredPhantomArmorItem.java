package dev.twilightwonderland.relic;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import twilightforest.item.PhantomArmorItem;
import twilightforest.enums.TwilightArmorMaterial;

public final class AlteredPhantomArmorItem extends PhantomArmorItem {
    public AlteredPhantomArmorItem(Type type, Properties properties) {
        super(TwilightArmorMaterial.ARMOR_PHANTOM, type, properties);
    }

    @Override
    public String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, String layer) {
        return TwilightWonderland.MOD_ID + ":textures/armor/altered_phantom_1.png";
    }
}
