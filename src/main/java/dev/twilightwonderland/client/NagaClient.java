package dev.twilightwonderland.client;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.naga.NagaGeoRenderer;
import dev.twilightwonderland.client.naga.ResonantScaleRenderer;
import dev.twilightwonderland.client.naga.NagaRemnantRenderer;
import dev.twilightwonderland.client.naga.NagaBloodRenderer;
import dev.twilightwonderland.combat.naga.*;
import dev.twilightwonderland.config.NagaStartupConfig;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.entity.boss.Naga;
import twilightforest.init.TFEntities;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class NagaClient {
    public static void receive(NagaNetwork.State packet) {
        if (!NagaStartupConfig.enabled()) return;
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(packet.id()) instanceof Naga naga && naga.getUUID().equals(packet.uuid()))
            ((NagaAccess) naga).twilightWonderland$combat().receive(packet.tick(), packet.sequence(),
                    packet.action(), packet.age(), packet.count(), packet.poses(), packet.recovering(),
                    packet.enraged(), packet.roarOrigin(), packet.jaw(),packet.fan(),packet.dismembered());
    }
    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            if (NagaStartupConfig.enabled()) event.registerEntityRenderer(TFEntities.NAGA.get(), NagaGeoRenderer::new);
            event.registerEntityRenderer(NagaEntities.SCALE.get(), ResonantScaleRenderer::new);
            event.registerEntityRenderer(NagaEntities.REMNANT.get(), NagaRemnantRenderer::new);
            event.registerEntityRenderer(NagaEntities.BLOOD_STAIN.get(),NagaBloodRenderer::new);
        }
    }
}
