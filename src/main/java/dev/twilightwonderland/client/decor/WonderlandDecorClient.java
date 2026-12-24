package dev.twilightwonderland.client.decor;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.decor.WonderlandDecorContent;
import net.minecraft.ChatFormatting;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class WonderlandDecorClient {
    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
    public static final class Tooltips {
        @SubscribeEvent public static void tooltip(ItemTooltipEvent event) {
            var stack = event.getItemStack();
            String key = stack.is(WonderlandDecorContent.TEA_CHAIR_ITEM.get()) ? "chair"
                    : stack.is(WonderlandDecorContent.TEAPOT_ITEM.get()) ? "pot"
                    : stack.is(WonderlandDecorContent.CAKE_STAND_ITEM.get()) ? "stand"
                    : stack.is(WonderlandDecorContent.TEACUP_ITEM.get())
                    || stack.is(WonderlandDecorContent.CHIPPED_CUP.get().asItem()) ? "drink" : null;
            if (key != null) event.getToolTip().add(Component.translatable("tea.twilight_wonderland." + key)
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(WonderlandDecorContent.SWING_ENTITY.get(), WonderlandSwingRenderer::new);
        event.registerBlockEntityRenderer(WonderlandDecorContent.TEA_SETTING.get(), TeaSettingRenderer::new);
        event.registerEntityRenderer(WonderlandDecorContent.TEA_SEAT.get(), NoopRenderer::new);
        event.registerEntityRenderer(WonderlandDecorContent.SWING_SEAT.get(), NoopRenderer::new);
    }

    private WonderlandDecorClient() {}
}
