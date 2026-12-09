package dev.twilightwonderland.client.item;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.revolver.FirearmItem;
import dev.twilightwonderland.combat.revolver.RevolverItem;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class RevolverHud {
    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Models {
        @SubscribeEvent
        public static void register(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                var revolver = WonderlandItems.REVOLVER.get();
                ItemProperties.register(revolver, ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "tied_scalpel"),
                        (stack, level, entity, seed) -> RevolverItem.hasScalpel(stack) ? 1.0F : 0.0F);
                ItemProperties.register(revolver, ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "reloading"),
                        (stack, level, entity, seed) -> FirearmPose.cylinderOpen(stack, entity));
            });
        }
    }

    @SubscribeEvent
    public static void render(RenderGuiOverlayEvent.Post event) {
        if (!event.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id())) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.player.isSpectator() || minecraft.options.hideGui
                || !minecraft.options.getCameraType().isFirstPerson()) return;
        ItemStack stack = minecraft.player.isUsingItem() ? minecraft.player.getUseItem() : minecraft.player.getMainHandItem();
        if (!(stack.getItem() instanceof FirearmItem)) stack = minecraft.player.getMainHandItem();
        if (!(stack.getItem() instanceof FirearmItem)) stack = minecraft.player.getOffhandItem();
        if (!(stack.getItem() instanceof FirearmItem firearm)) return;

        GuiGraphics graphics = event.getGuiGraphics();
        int size = firearm.profile().capacity();
        int width = size * 4 - 1;
        int left = (graphics.guiWidth() - width) / 2;
        int top = graphics.guiHeight() / 2 + 19;
        int loaded = firearm.loaded(stack);
        int index = firearm.cylinderIndex(stack);
        for (int i = 0; i < size; i++) {
            int x = left + 4 * i;
            int offset = Math.floorMod(i - index, size);
            graphics.fill(x, top, x + 3, top + 3, 0xbf211a19);
            if (offset < loaded) graphics.fill(x, top + 1, x + 3, top + 3, offset == 0 ? 0xffefd8a2 : 0xffb89c67);
        }
        if (minecraft.player.isUsingItem() && minecraft.player.getUseItem() == stack) {
            float progress = (float) minecraft.player.getTicksUsingItem() / stack.getUseDuration();
            graphics.fill(left, top + 5, left + (int) (width * progress), top + 6, 0xffb89c67);
        }
    }

    private RevolverHud() {}
}
