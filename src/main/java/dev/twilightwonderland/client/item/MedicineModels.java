package dev.twilightwonderland.client.item;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MedicineModels {
    public static final ResourceLocation BODY = id("syringe_body");
    public static final ResourceLocation PLUNGER = id("syringe_plunger");
    public static final ResourceLocation FLUID = id("syringe_fluid");
    public static final ResourceLocation BOTTLE = id("tablet_bottle");
    public static final ResourceLocation CAP = id("tablet_cap");
    public static final ResourceLocation TABLET = id("tablet");

    private static ResourceLocation id(String name) {
        return new ResourceLocation(TwilightWonderland.MOD_ID, "item/medicine/" + name);
    }

    @SubscribeEvent
    public static void register(ModelEvent.RegisterAdditional event) {
        for (ResourceLocation id : new ResourceLocation[]{BODY, PLUNGER, FLUID, BOTTLE, CAP, TABLET}) {
            event.register(id);
        }
    }

    private MedicineModels() {}
}
