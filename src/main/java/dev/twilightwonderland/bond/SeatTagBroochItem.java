package dev.twilightwonderland.bond;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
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
import java.util.UUID;

/**
 * Mad Hatter Lv.2 Bond Keepsake — "10/6 座签胸针" (10/6 Seat-Tag Brooch).
 * <ul>
 *   <li>Extends Grappling Hook Seat-Anchor max tether length by +6 blocks (24m → 30m).</li>
 *   <li>Grants a crisp Swiftness I burst after Swing Grapple slingshot or ledge mantle release.</li>
 *   <li>Provides +8% movement speed when pinned in a Curios charm slot.</li>
 * </ul>
 */
public final class SeatTagBroochItem extends Item implements ICurioItem {
    public static final double SPEED_BONUS = 0.08D;

    public SeatTagBroochItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.RARE));
    }

    public static boolean isEquipped(LivingEntity entity) {
        if (entity == null) return false;
        return CuriosApi.getCuriosInventory(entity)
                .map(inv -> inv.isEquipped(WonderlandItems.SEAT_TAG_BROOCH.get()))
                .orElse(false);
    }

    /** Grapple perks work both when worn in Curios charm slot OR kept directly in the player's inventory. */
    public static boolean isActiveFor(Player player) {
        if (player == null) return false;
        if (isEquipped(player)) return true;
        return player.getInventory().contains(new ItemStack(WonderlandItems.SEAT_TAG_BROOCH.get()));
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return SevenCursesWatch.SLOT_CHARM.equals(slotContext.identifier());
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(SlotContext slotContext, UUID uuid, ItemStack stack) {
        Multimap<Attribute, AttributeModifier> mods = HashMultimap.create();
        mods.put(Attributes.MOVEMENT_SPEED, new AttributeModifier(
                uuid, "twilight_wonderland:seat_tag_brooch_speed", SPEED_BONUS, AttributeModifier.Operation.MULTIPLY_TOTAL));
        return mods;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.twilight_wonderland.seat_tag_brooch.effect")
                .withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("tooltip.twilight_wonderland.seat_tag_brooch.effect2")
                .withStyle(ChatFormatting.RED));
        lines.add(Component.translatable("tooltip.twilight_wonderland.seat_tag_brooch.lore")
                .withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC));
    }
}
