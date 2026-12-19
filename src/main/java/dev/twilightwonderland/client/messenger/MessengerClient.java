package dev.twilightwonderland.client.messenger;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.companion.CompanionRenderer;
import dev.twilightwonderland.client.companion.CompanionScreen;
import dev.twilightwonderland.client.companion.RabbitBodyAccessoriesModel;
import dev.twilightwonderland.client.companion.RabbitBodyCompatAccessoriesLayer;
import dev.twilightwonderland.client.lake.PastRabbitRenderer;
import dev.twilightwonderland.companion.CompanionEntities;
import dev.twilightwonderland.companion.CompanionMenus;
import dev.twilightwonderland.item.RabbitCharmItem;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.lake.WonderlandLakeContent;
import dev.twilightwonderland.messenger.MessengerEntities;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MessengerClient {
    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(MessengerEntities.RABBIT.get(), MessengerRenderer::new);
        event.registerEntityRenderer(MessengerEntities.DEALER.get(), DealerRenderer::new);
        event.registerEntityRenderer(MessengerEntities.DEALER_BOSS.get(), DealerBossRenderer::new);
        event.registerEntityRenderer(MessengerEntities.DEALER_CARD.get(), DealerCardRenderer::new);
        event.registerEntityRenderer(MessengerEntities.DEALER_BULLET.get(), DealerBulletRenderer::new);
        event.registerEntityRenderer(MessengerEntities.DEALER_CHIP.get(), DealerChipRenderer::new);
        event.registerEntityRenderer(CompanionEntities.ALICE_COMPANION.get(), CompanionRenderer::new);
        event.registerEntityRenderer(WonderlandLakeContent.PAST_RABBIT.get(), PastRabbitRenderer::new);
    }

    @SubscribeEvent
    public static void layerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(RabbitBodyAccessoriesModel.LAYER_LOCATION, RabbitBodyAccessoriesModel::createLayer);
    }

    @SubscribeEvent
    public static void addPlayerLayers(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new RabbitBodyCompatAccessoriesLayer(playerRenderer, event.getEntityModels()));
            }
        }
    }

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ItemProperties.register(
                    WonderlandItems.RABBIT_CHARM.get(),
                    new ResourceLocation(TwilightWonderland.MOD_ID, "future"),
                    (stack, level, entity, seed) -> RabbitCharmItem.isFutureState(stack) ? 1.0F : 0.0F);
            MenuScreens.register(CompanionMenus.COMPANION_MENU.get(), CompanionScreen::new);
        });
    }

    private MessengerClient() {}
}
