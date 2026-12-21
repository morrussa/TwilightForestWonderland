package dev.twilightwonderland.morrow;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Vanilla day sky and the user's cloud quality setting, with the deck below the viaducts. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class MorrowSky {
    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Effects extends DimensionSpecialEffects.OverworldEffects {
        @SubscribeEvent
        public static void register(RegisterDimensionSpecialEffectsEvent event) {
            event.register(Morrow.ID, new Effects());
        }

        @Override public float getCloudHeight() { return Archipelago.CLOUD_DECK; }
    }

    private static float mist(ViewportEvent event) {
        var level = Minecraft.getInstance().level;
        var camera = event.getCamera();
        if (level == null || !Morrow.in(level) || camera.getFluidInCamera() != FogType.NONE
                || camera.getEntity() instanceof LivingEntity eye
                && (eye.hasEffect(MobEffects.BLINDNESS) || eye.hasEffect(MobEffects.DARKNESS))) return 0;
        // Keep the streets clear, and soften distant rock as the player flies below the deck.
        double t = (Archipelago.CLOUD_DECK + 19 - camera.getPosition().y) / 36.0;
        return (float) Mth.smoothstep(Mth.clamp(t, 0, 1));
    }

    @SubscribeEvent
    public static void color(ViewportEvent.ComputeFogColor event) {
        float t = mist(event) * .8F;
        if (t <= 0) return;
        event.setRed(Mth.lerp(t, event.getRed(), .95F));
        event.setGreen(Mth.lerp(t, event.getGreen(), .94F));
        event.setBlue(Mth.lerp(t, event.getBlue(), .91F));
    }

    @SubscribeEvent
    public static void fog(ViewportEvent.RenderFog event) {
        if (event.getMode() != FogRenderer.FogMode.FOG_TERRAIN) return;
        float t = mist(event);
        if (t <= 0) return;
        float far = event.getFarPlaneDistance();
        event.setNearPlaneDistance(Mth.lerp(t, event.getNearPlaneDistance(), 0));
        event.setFarPlaneDistance(Mth.lerp(t, far, Math.min(far, 38)));
        event.setCanceled(true);
    }

    private MorrowSky() {}
}
