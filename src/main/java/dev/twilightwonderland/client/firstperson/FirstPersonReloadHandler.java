package dev.twilightwonderland.client.firstperson;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class FirstPersonReloadHandler {
    @SubscribeEvent
    public static void modelsReloaded(ModelEvent.BakingCompleted event) {
        Minecraft.getInstance().execute(FirstPersonController::reset);
    }

    private FirstPersonReloadHandler() {}
}
