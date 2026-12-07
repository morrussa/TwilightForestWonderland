package dev.twilightwonderland.client.narrative;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.hallucination.ClientHallucinationState;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.RabbitCharmItem;
import dev.twilightwonderland.item.SedativeItem;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.client.gui.screens.Screen;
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

        if (stack.is(WonderlandItems.RABBIT_CHARM.get()) && !RabbitCharmItem.isFutureState(stack)
                && Screen.hasShiftDown()) {
            int mask = SevenCursesWatch.getMaskFromStack(stack);
            toolTip.add(Component.translatable("tooltip.twilight_wonderland.watch_header")
                    .withStyle(ChatFormatting.GOLD));
            for (SevenCursesWatch.Stage stage : SevenCursesWatch.Stage.values()) {
                boolean reversed = (mask & stage.bit()) != 0;
                toolTip.add(Component.translatable(reversed ? stage.defenseTooltipKey() : stage.offenseTooltipKey())
                        .withStyle(reversed ? ChatFormatting.AQUA : ChatFormatting.GOLD));
            }
            return;
        }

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
        if (lore.isPresent()) {
            if (Screen.hasShiftDown() || WonderlandClientConfig.alwaysShowItemLore()) {
                toolTip.add(Component.translatable(lore.get().baseKey()).withStyle(ChatFormatting.DARK_GRAY));
            }
            if (ClientSen.get() <= lowSenThreshold()) {
                for (String line : Component.translatable(lore.get().lowSenKey()).getString().split("\n")) {
                    toolTip.add(Component.literal(line).withStyle(ChatFormatting.DARK_PURPLE));
                }
            }
        }

        // Module C2: Occasional cognitive tooltip corruption on ordinary food/gear during hallucinations
        if (ClientHallucinationState.uiTooltipsAllowed()
                && ClientHallucinationState.activeTier() >= 3
                && !(stack.getItem() instanceof SedativeItem)
                && !stack.is(WonderlandItems.EAT_ME.get())
                && !stack.is(WonderlandItems.DRINK_ME.get())) {
            boolean food = stack.isEdible();
            boolean gear = !food && stack.isDamageableItem();
            if (food || gear) {
                long bucket = ClientHallucinationState.localTicks() / 140L;
                int hash = Math.abs((id == null ? 0 : id.hashCode()) * 31 + (int) bucket);
                int threshold = ClientHallucinationState.activeTier() >= 5 ? 52 : 30;
                if (hash % 100 < threshold) {
                    String key = food
                            ? "tooltip.twilight_wonderland.hallucination.food." + (hash % 5)
                            : "tooltip.twilight_wonderland.hallucination.gear." + (hash % 4);
                    toolTip.add(Component.translatable(key).withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
                }
            }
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
