package dev.twilightwonderland.client.grapple;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.renderer.item.ItemProperties;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class GrappleModels {
    public static final ResourceLocation CHASSIS = ResourceLocation.fromNamespaceAndPath(
            TwilightWonderland.MOD_ID, "item/hatter_grapple_hook_chassis");
    public static final ResourceLocation REEL = ResourceLocation.fromNamespaceAndPath(
            TwilightWonderland.MOD_ID, "item/hatter_grapple_hook_reel");
    public static final ResourceLocation SPOOL = ResourceLocation.fromNamespaceAndPath(
            TwilightWonderland.MOD_ID, "item/hatter_grapple_hook_spool");
    public static final ResourceLocation CLAW = ResourceLocation.fromNamespaceAndPath(
            TwilightWonderland.MOD_ID, "item/hatter_grapple_hook_claw");

    public static boolean available(ModelManager models) {
        var missing = models.getMissingModel();
        return models.getModel(CHASSIS) != missing
                && models.getModel(REEL) != missing
                && models.getModel(SPOOL) != missing
                && models.getModel(CLAW) != missing;
    }

    @SubscribeEvent
    public static void register(ModelEvent.RegisterAdditional event) {
        event.register(CHASSIS);
        event.register(REEL);
        event.register(SPOOL);
        event.register(CLAW);
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(WonderlandItems.HATTER_GRAPPLE_HOOK.get(),
                ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "cast"),
                (stack, level, holder, seed) -> {
                    if (holder == null) return 0;
                    for (var e : GrappleClientState.entries()) {
                        if (e.entityId != holder.getId() || !e.deployed(net.minecraft.client.Minecraft.getInstance().getFrameTime())) continue;
                        boolean main = (holder.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT) == e.rightArm;
                        return stack == (main ? holder.getMainHandItem() : holder.getOffhandItem()) ? 1 : 0;
                    }
                    return 0;
                }));
    }

    private GrappleModels() {}
}
