package dev.twilightwonderland.combat.revolver;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;

abstract class WeaponItem extends Item {
    protected WeaponItem() {
        super(new Properties().stacksTo(1));
    }

    protected static Multimap<Attribute, AttributeModifier> meleeModifiers(double damage, double speed) {
        return ImmutableMultimap.of(
                Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID,
                        "Weapon modifier", damage, AttributeModifier.Operation.ADDITION),
                Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID,
                        "Weapon modifier", speed, AttributeModifier.Operation.ADDITION));
    }
}
