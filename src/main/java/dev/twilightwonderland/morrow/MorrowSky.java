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
                && (eye.hasEffect(MobEffects.BLINDNESS) || eye.hasEffect(MobEffects.DARKNESS))) return -1;
        // A long, silvery falloff on the streets; almost opaque below the cloud bank.
        double t = (Archipelago.CLOUD_DECK + 19 - camera.getPosition().y) / 36.0;
        return (float) Mth.smoothstep(Mth.clamp(t, 0, 1));
    }

    @SubscribeEvent
    public static void color(ViewportEvent.ComputeFogColor event) {
        float t = mist(event);
        if (t < 0) return;
        event.setRed(Mth.lerp(.72F, event.getRed(), .835F + t * .12F));
        event.setGreen(Mth.lerp(.72F, event.getGreen(), .852F + t * .09F));
        event.setBlue(Mth.lerp(.72F, event.getBlue(), .86F + t * .06F));
    }

    @SubscribeEvent
    public static void fog(ViewportEvent.RenderFog event) {
        if (event.getMode() != FogRenderer.FogMode.FOG_TERRAIN) return;
        float t = mist(event);
        if (t < 0) return;
        float far = event.getFarPlaneDistance();
        float end = Math.min(far, Mth.lerp(t, 218, 38));
        event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), (1 - t) * Math.min(10, end * .07F)));
        event.setFarPlaneDistance(end);
        event.setCanceled(true);
    }

    private MorrowSky() {}
}
