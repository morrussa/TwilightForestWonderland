package dev.twilightwonderland.client;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.lich.LichCrownOrbRenderer;
import dev.twilightwonderland.client.lich.LichGeoRenderer;
import dev.twilightwonderland.client.lich.LichGrabCinematicClient;
import dev.twilightwonderland.client.lich.LichStudioBlackoutClient;
import dev.twilightwonderland.combat.lich.LichEntities;
import dev.twilightwonderland.combat.lich.LichNetwork;
import dev.twilightwonderland.combat.lich.WonderlandLich;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class LichClient {
    public static void receive(LichNetwork.State packet) {
        var level = Minecraft.getInstance().level;
        if (level != null
                && level.getEntity(packet.entityId()) instanceof WonderlandLich lich
                && lich.getUUID().equals(packet.uuid())) {
            lich.twilightWonderland$combat().receiveClientState(packet);
        }
    }

    public static void receiveGrab(LichNetwork.GrabCinematic packet) {
        LichGrabCinematicClient.handlePacket(packet);
    }

    public static void receiveBlackout(LichNetwork.BlackoutCue packet) {
        LichStudioBlackoutClient.trigger(packet.durationTicks());
    }

    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class LichRegistration {
        @SubscribeEvent
        public static void registerLichRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(LichEntities.WONDERLAND_LICH.get(), LichGeoRenderer::new);
            event.registerEntityRenderer(LichEntities.CROWN_ORB.get(), LichCrownOrbRenderer::new);
        }
    }

    private LichClient() {
    }
}
