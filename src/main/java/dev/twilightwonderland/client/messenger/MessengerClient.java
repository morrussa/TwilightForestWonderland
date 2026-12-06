package dev.twilightwonderland.client.messenger;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.companion.CompanionRenderer;
import dev.twilightwonderland.companion.CompanionEntities;
import dev.twilightwonderland.messenger.MessengerEntities;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MessengerClient {
    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(MessengerEntities.RABBIT.get(), MessengerRenderer::new);
        event.registerEntityRenderer(CompanionEntities.ALICE_COMPANION.get(), CompanionRenderer::new);
    }
    private MessengerClient() {}
}
