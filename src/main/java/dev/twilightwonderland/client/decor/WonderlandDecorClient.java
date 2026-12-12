package dev.twilightwonderland.client.decor;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.decor.WonderlandDecorContent;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class WonderlandDecorClient {
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(WonderlandDecorContent.SWING_ENTITY.get(), WonderlandSwingRenderer::new);
        event.registerEntityRenderer(WonderlandDecorContent.SWING_SEAT.get(), NoopRenderer::new);
    }

    private WonderlandDecorClient() {}
}
