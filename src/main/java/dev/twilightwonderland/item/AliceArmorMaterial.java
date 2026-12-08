package dev.twilightwonderland.item;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.crafting.Ingredient;

/**
 * Floor-guaranteeing vanilla-tier cloth & leather armor material for the Alice attire set.
 * Balanced around iron-to-diamond durability and absorption synergy (plus the Watch's Stage III/IV perks).
 */
public enum AliceArmorMaterial implements ArmorMaterial {
    ALICE;

    private static final int[] BASE_DURABILITY = {13, 15, 16, 11};
    private static final int DURABILITY_MULTIPLIER = 26;
    // Boots, Leggings, Chestplate, Helmet
    private static final int[] PROTECTION = {2, 5, 6, 2};

    @Override
    public int getDurabilityForType(ArmorItem.Type type) {
        return BASE_DURABILITY[type.getSlot().getIndex()] * DURABILITY_MULTIPLIER;
    }

    @Override
    public int getDefenseForType(ArmorItem.Type type) {
        return PROTECTION[type.getSlot().getIndex()];
    }

    @Override
    public int getEnchantmentValue() {
        return 18;
    }

    @Override
    public SoundEvent getEquipSound() {
        return SoundEvents.ARMOR_EQUIP_LEATHER;
    }

    @Override
    public Ingredient getRepairIngredient() {
        return Ingredient.of(ItemTags.WOOL);
    }

    @Override
    public String getName() {
        return TwilightWonderland.MOD_ID + ":alice";
    }

    @Override
    public float getToughness() {
        return 1.0F;
    }

    @Override
    public float getKnockbackResistance() {
        return 0.0F;
    }
}
