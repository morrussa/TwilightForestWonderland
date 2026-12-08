package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.platform.InputConstants;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionNetwork;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class CompanionKeyHandler {
    public static final KeyMapping WATCH_KEY = new KeyMapping(
            "key.twilight_wonderland.watch_action",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            "key.categories.twilight_wonderland");
    public static final KeyMapping ORDER_KEY = new KeyMapping(
            "key.twilight_wonderland.companion_order",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            "key.categories.twilight_wonderland");
    private static boolean orderHeld;

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        while (WATCH_KEY.consumeClick()) {
            if (mc.player != null) {
                boolean cycle = Screen.hasShiftDown() || mc.player.isShiftKeyDown();
                CompanionNetwork.sendWatchKey(cycle);
            }
        }
        boolean orderPressed = false;
        while (ORDER_KEY.consumeClick()) orderPressed = true;
        if (orderPressed && !orderHeld && mc.player != null && mc.screen == null && !PocketWatchDragHandler.isDragging()) {
            CompanionNetwork.sendOrderKey(mc.player.isShiftKeyDown());
        }
        orderHeld = ORDER_KEY.isDown();
    }

    private CompanionKeyHandler() {}
}
