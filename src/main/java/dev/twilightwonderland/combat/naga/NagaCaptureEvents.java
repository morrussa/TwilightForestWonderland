package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.NagaStartupConfig;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.entity.boss.Naga;

@Mod.EventBusSubscriber(modid=TwilightWonderland.MOD_ID)
public final class NagaCaptureEvents {
    @SubscribeEvent public static void mount(EntityMountEvent event){
        if(!NagaStartupConfig.enabled())return;
        if(event.isDismounting()&&event.getEntityBeingMounted() instanceof Naga naga&&!naga.level().isClientSide&&naga.isAlive()
                &&event.getEntityMounting().isAlive()&&!event.getEntityMounting().isRemoved()
                &&event.getEntityMounting().level()==naga.level()){
            var air=((NagaAccess)naga).twilightWonderland$combat().air();
            if(air.isCaptured(event.getEntityMounting())&&!air.releasing())event.setCanceled(true);
        }
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event){
        if(NagaStartupConfig.enabled()&&event.getEntity().getVehicle() instanceof Naga naga)
            ((NagaAccess)naga).twilightWonderland$combat().air().release(true);
    }
    private NagaCaptureEvents(){}
}
