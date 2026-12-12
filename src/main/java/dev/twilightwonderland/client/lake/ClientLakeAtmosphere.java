package dev.twilightwonderland.client.lake;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.lake.DrownedLocketItem;
import dev.twilightwonderland.sen.ClientSen;
import dev.twilightwonderland.worldgen.LakeOfTearsRegion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Dual-SEN & Abyssal-Depth underwater vision renderer for Wonderland's Lake of Tears and Twilight Lakes.
 * - Replaces vanilla's suffocatingly murky water fog with crisp, readable sightlines (46-80+ blocks)
 *   so players can spot sunken wrecks, chained lanterns, Tear Vents, and abyssal cliffs.
 * - Smoothly shifts hue with vertical chasm depth (pale fairytale cerulean near the surface ->
 *   Alex's Caves-inspired deep pelagic slate-indigo in the Abyssal Chasm trenches) and SEN polarity
 *   (deep bruised twilight violet at Low SEN).
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class ClientLakeAtmosphere {
    private static final float BASE_HIGH_SEN_FAR = 50.0F;
    private static final float BASE_LOW_SEN_FAR = 36.0F;
    private static final float LOCKET_BONUS_FAR = 20.0F;
    private static final float SONAR_BONUS_FAR = 26.0F;

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getType() != FogType.WATER) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !WonderlandLevels.isWonderland(mc.level)) return;

        boolean lowSen = ClientSen.get() <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
        boolean hasLocket = DrownedLocketItem.isEquipped(player);
        float sonar = ClientLakeSonar.activeClarityBoost();

        // Depth factor: 0 near sea level (y >= -4), 1 in the deep Abyssal Chasm (y <= -20)
        float depth = depthFactor(mc.level.getSeaLevel(), event.getCamera().getPosition().y);
        float baseFar = lowSen ? BASE_LOW_SEN_FAR : BASE_HIGH_SEN_FAR;
        // Gently tighten slightly at chasm bottom for abyssal scale, yet keep far clearer than vanilla
        float far = baseFar - depth * (lowSen ? 6.0F : 8.0F);
        if (hasLocket) far += LOCKET_BONUS_FAR;
        far += sonar * SONAR_BONUS_FAR;

        float near = -4.0F;
        if (event.getFarPlaneDistance() < far) {
            event.setNearPlaneDistance(near);
            event.setFarPlaneDistance(far);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
        if (event.getCamera().getFluidInCamera() != FogType.WATER) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !WonderlandLevels.isWonderland(mc.level)) return;

        BlockPos camBlock = BlockPos.containing(event.getCamera().getPosition());
        Holder<Biome> biome = mc.level.getBiome(camBlock);
        boolean inTearLake = biome.is(LakeOfTearsRegion.BIOME);
        boolean lowSen = ClientSen.get() <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
        float depth = depthFactor(mc.level.getSeaLevel(), event.getCamera().getPosition().y);
        float sonar = ClientLakeSonar.activeClarityBoost();

        float r, g, b;
        if (lowSen) {
            // Low-SEN black-fairytale truth: bruised deep indigo-violet abyssal waters
            r = Mth.lerp(depth, 0.11F, 0.05F);
            g = Mth.lerp(depth, 0.14F, 0.06F);
            b = Mth.lerp(depth, 0.26F, 0.14F);
        } else if (inTearLake) {
            // High-SEN Lake of Tears: clear fairytale cerulean near top -> Alex's Caves abyssal teal-slate below
            r = Mth.lerp(depth, 0.13F, 0.03F);
            g = Mth.lerp(depth, 0.34F, 0.12F);
            b = Mth.lerp(depth, 0.48F, 0.22F);
        } else {
            // Ordinary Wonderland Twilight Lakes / Streams: misty clear blue-teal
            r = Mth.lerp(depth, 0.14F, 0.06F);
            g = Mth.lerp(depth, 0.32F, 0.15F);
            b = Mth.lerp(depth, 0.42F, 0.24F);
        }

        // Tracer Sonar pulse subtly washes the water in crisp golden-cyan luminance
        if (sonar > 0.01F) {
            r = Mth.lerp(sonar * 0.22F, r, 0.38F);
            g = Mth.lerp(sonar * 0.28F, g, 0.62F);
            b = Mth.lerp(sonar * 0.28F, b, 0.68F);
        }

        event.setRed(r);
        event.setGreen(g);
        event.setBlue(b);
    }

    private static float depthFactor(int seaLevel, double camY) {
        double below = seaLevel - camY;
        return Mth.clamp((float) ((below - 4.0D) / 18.0D), 0.0F, 1.0F);
    }

    private ClientLakeAtmosphere() {}
}
