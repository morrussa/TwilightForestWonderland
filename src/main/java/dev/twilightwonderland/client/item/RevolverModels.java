package dev.twilightwonderland.client.item;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class RevolverModels {
    public static final ResourceLocation BODY = id("body");
    public static final ResourceLocation TIED_BODY = id("tied_body");
    public static final ResourceLocation CYLINDER = id("cylinder");
    public static final ResourceLocation EJECTOR_ROD = id("ejector_rod");
    public static final ResourceLocation OPEN_YOKE = id("open_yoke");
    public static final ResourceLocation ROUND = id("round");

    private static ResourceLocation id(String name) {
        return new ResourceLocation(TwilightWonderland.MOD_ID, "item/revolver_parts/" + name);
    }

    @SubscribeEvent
    public static void register(ModelEvent.RegisterAdditional event) {
        for (ResourceLocation id : new ResourceLocation[]{BODY, TIED_BODY, CYLINDER, EJECTOR_ROD, OPEN_YOKE, ROUND}) {
            event.register(id);
        }
    }

    private RevolverModels() {}
}
