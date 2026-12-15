package dev.twilightwonderland.client;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.naga.NagaBloodRenderer;
import dev.twilightwonderland.client.naga.NagaGeoRenderer;
import dev.twilightwonderland.client.naga.NagaRemnantRenderer;
import dev.twilightwonderland.client.naga.ResonantScaleRenderer;
import dev.twilightwonderland.combat.naga.NagaEntities;
import dev.twilightwonderland.combat.naga.NagaNetwork;
import dev.twilightwonderland.combat.naga.WonderlandNaga;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class NagaClient {
    public static void receive(NagaNetwork.State packet) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(packet.id()) instanceof WonderlandNaga naga && naga.getUUID().equals(packet.uuid())) {
            naga.twilightWonderland$combat().receive(packet.tick(), packet.sequence(),
                    packet.action(), packet.age(), packet.count(), packet.poses(), packet.recovering(),
                    packet.enraged(), packet.roarOrigin(), packet.jaw(), packet.fan(), packet.dismembered());
        }
    }

    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class NagaRegistration {
        @SubscribeEvent
        public static void registerNagaRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(NagaEntities.WONDERLAND_NAGA.get(), NagaGeoRenderer::new);
            event.registerEntityRenderer(NagaEntities.SCALE.get(), ResonantScaleRenderer::new);
            event.registerEntityRenderer(NagaEntities.REMNANT.get(), NagaRemnantRenderer::new);
            event.registerEntityRenderer(NagaEntities.BLOOD_STAIN.get(), NagaBloodRenderer::new);
        }
    }
}
