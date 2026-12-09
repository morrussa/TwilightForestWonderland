package dev.twilightwonderland.client.revolver;

import com.mojang.blaze3d.platform.InputConstants;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.revolver.GunAttachments;
import dev.twilightwonderland.combat.revolver.menu.GunAttachmentMenus;
import dev.twilightwonderland.combat.revolver.menu.GunAttachmentNetwork;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class GunAttachmentClient {
    private static final KeyMapping OPEN_ATTACHMENTS = new KeyMapping("key.twilight_wonderland.gun_attachments",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, KeyMapping.CATEGORY_INVENTORY);

    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent
        public static void registerKeys(RegisterKeyMappingsEvent event) {
            event.register(OPEN_ATTACHMENTS);
        }

        @SubscribeEvent
        public static void clientSetup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> MenuScreens.register(GunAttachmentMenus.GUN_ATTACHMENTS.get(), GunAttachmentScreen::new));
        }
    }

    @SubscribeEvent
    public static void clientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        while (OPEN_ATTACHMENTS.consumeClick()) {
            if (minecraft.screen != null || minecraft.player == null
                    || !minecraft.player.isAlive() || minecraft.player.isSpectator()) continue;
            ItemStack gun = minecraft.player.getMainHandItem();
            if (gun.getCount() == 1 && !GunAttachments.slots(gun).isEmpty()) {
                GunAttachmentNetwork.sendOpenRequest(minecraft.player.getInventory().selected);
            }
        }
    }

    private GunAttachmentClient() {}
}
