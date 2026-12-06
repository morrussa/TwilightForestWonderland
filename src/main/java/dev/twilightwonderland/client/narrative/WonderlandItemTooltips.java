package dev.twilightwonderland.client.narrative;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import dev.twilightwonderland.narrative.WonderlandItemLore;
import dev.twilightwonderland.sen.ClientSen;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.Optional;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class WonderlandItemTooltips {
    private static final int FALLBACK_LOW_SEN = 30;

    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty()) return;
        List<Component> toolTip = event.getToolTip();

        Optional<WonderlandArchiveBooks.Folio> folio = WonderlandArchiveBooks.identify(stack);
        if (folio.isPresent()) {
            toolTip.add(Component.translatable(folio.get().subtitleKey())
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            toolTip.add(Component.translatable("tooltip.twilight_wonderland.folio.hint")
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
            return;
        }

        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        Optional<WonderlandItemLore.LoreKeys> lore = WonderlandItemLore.lookup(id);
        if (lore.isEmpty()) return;

        toolTip.add(Component.translatable(lore.get().baseKey())
                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        if (ClientSen.get() <= lowSenThreshold()) {
            toolTip.add(Component.translatable(lore.get().lowSenKey())
                    .withStyle(ChatFormatting.DARK_PURPLE));
        }
    }

    private static int lowSenThreshold() {
        try {
            if (WonderlandConfig.SPEC.isLoaded()) {
                return WonderlandConfig.LOW_SEN_THRESHOLD.get();
            }
        } catch (RuntimeException ignored) {
        }
        return FALLBACK_LOW_SEN;
    }

    private WonderlandItemTooltips() {}
}
