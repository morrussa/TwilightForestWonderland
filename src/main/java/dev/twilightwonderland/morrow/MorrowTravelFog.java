package dev.twilightwonderland.morrow;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The cloud-house stalk guides the eye; it never activates a transfer by itself. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class MorrowTravelFog {
    private static float strength;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !WonderlandLevels.isWonderland(mc.level)
                || mc.player.isSpectator() || !mc.player.isAlive()) {
            strength = 0;
            return;
        }
        var climb = MorrowTravelStalk.climb(mc.level, mc.player.blockPosition());
        float amount = climb == null ? 0 : (float) climb.progress(mc.player.getY());
        strength = Mth.lerp(.28F, strength, amount * amount * (3 - 2 * amount));
    }

    private static boolean active(ViewportEvent event) {
        var mc = Minecraft.getInstance();
        return strength > .01F && mc.level != null && WonderlandLevels.isWonderland(mc.level)
                && event.getCamera().getEntity() == mc.player && event.getCamera().getFluidInCamera() == FogType.NONE;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void color(ViewportEvent.ComputeFogColor event) {
        if (!active(event)) return;
        event.setRed(Mth.lerp(strength, event.getRed(), .96F));
        event.setGreen(Mth.lerp(strength, event.getGreen(), .98F));
        event.setBlue(Mth.lerp(strength, event.getBlue(), 1F));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void fog(ViewportEvent.RenderFog event) {
        if (!active(event)) return;
        float clear = 1 - strength;
        float far = event.getFarPlaneDistance();
        event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), 0));
        event.setFarPlaneDistance(Math.min(far, 1.5F + far * clear * clear * clear));
        event.setCanceled(true);
    }

    private MorrowTravelFog() {}
}
