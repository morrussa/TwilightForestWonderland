package dev.twilightwonderland.client.lich;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Brief, zero-lock ambient darkness dip synchronized to the Lich Tower's candles simultaneously
 * extinguishing during the Painter -> Beast Lich transformation.
 *
 * <p>Never locks camera, never steals player input, and never prints text.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class LichStudioBlackoutClient {
    private static int ticksRemaining;
    private static int totalDuration;

    public static void trigger(int durationTicks) {
        totalDuration = Math.max(8, durationTicks);
        ticksRemaining = totalDuration;
    }

    public static boolean isActive() {
        return ticksRemaining > 0;
    }

    public static float currentDarknessAlpha(float partialTick) {
        if (ticksRemaining <= 0 || totalDuration <= 0) {
            return 0.0F;
        }
        float elapsed = (totalDuration - ticksRemaining) + partialTick;
        float fadeIn = Mth.clamp(elapsed / 3.0F, 0.0F, 1.0F);
        float fadeOut = Mth.clamp((totalDuration - elapsed) / 5.5F, 0.0F, 1.0F);
        return Mth.clamp(Math.min(fadeIn, fadeOut) * 0.94F, 0.0F, 0.94F);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (ticksRemaining > 0) {
            ticksRemaining--;
        }
    }

    @SubscribeEvent
    public static void onRenderOverlay(RenderGuiOverlayEvent.Pre event) {
        if (ticksRemaining <= 0) {
            return;
        }
        // Render once right before the vignette/hotbar pass so the entire world dims cleanly.
        if (!event.getOverlay().id().getPath().equals("vignette")) {
            return;
        }
        float alpha = currentDarknessAlpha(event.getPartialTick());
        if (alpha <= 0.01F) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 245);
        GuiGraphics gui = event.getGuiGraphics();
        RenderSystem.enableBlend();
        gui.fill(0, 0, w, h, (a << 24) | 0x050309);
        RenderSystem.disableBlend();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ticksRemaining = 0;
        totalDuration = 0;
        LichPainterSubRenderer.clearCache();
    }

    private LichStudioBlackoutClient() {
    }
}
