package dev.twilightwonderland.client.armor;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.ArmorSet;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class ArmorSetTooltips {
    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        ArmorSet set = ArmorSet.of(event.getItemStack());
        if (set == null || set != ArmorSet.ALICE && !WonderlandConfig.twilightForestArmorBonuses()) return;
        Player player = event.getEntity();
        int count = player == null ? 0 : ArmorSet.inspect(player).count(set);
        int max = set.pieces().size();
        String key = set.translationKey();
        List<Component> tooltip = event.getToolTip();

        tooltip.add(Component.empty());
        tooltip.add(Component.translatable("tooltip.twilight_wonderland.armor_set.header",
                Component.translatable(key), count, max).withStyle(ChatFormatting.GOLD));
        if (set == ArmorSet.ALICE) {
            tooltip.add(Component.translatable(key + ".barrier").withStyle(ChatFormatting.AQUA));
        }
        addBonus(tooltip, key, count, 2);
        if (max == 4) addBonus(tooltip, key, count, 4);
        if (Screen.hasShiftDown()) {
            for (var id : set.pieces()) {
                Item piece = ForgeRegistries.ITEMS.getValue(id);
                if (!(piece instanceof ArmorItem armor)) continue;
                boolean equipped = player != null && player.getItemBySlot(armor.getEquipmentSlot()).is(piece);
                MutableComponent line = Component.literal("  ").append(Component.translatable(piece.getDescriptionId()));
                tooltip.add(line.withStyle(equipped ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY));
            }
        } else {
            tooltip.add(Component.translatable("tooltip.twilight_wonderland.armor_set.roster")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private static void addBonus(List<Component> tooltip, String key, int count, int threshold) {
        tooltip.add(Component.translatable("tooltip.twilight_wonderland.armor_set.bonus",
                threshold, Component.translatable(key + "." + threshold))
                .withStyle(count >= threshold ? ChatFormatting.GREEN : ChatFormatting.GRAY));
    }

    private ArmorSetTooltips() {}
}
