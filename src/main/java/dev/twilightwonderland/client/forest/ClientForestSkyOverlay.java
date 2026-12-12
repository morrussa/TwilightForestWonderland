package dev.twilightwonderland.client.forest;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.config.WonderlandClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * Renders two delicate undulating fairytale aurora veil ribbons high in Wonderland's twilight sky.
 * Strictly isolated to {@link WonderlandLevels#KEY}, saves/restores GL state cleanly, and fades
 * smoothly underground, in Dark Forest, and as SEN falls.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class ClientForestSkyOverlay {
    private static final int RIBBON_SEGMENTS = 40;

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        if (!WonderlandClientConfig.magicForestSkyShimmerEnabled()) return;

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null || !WonderlandLevels.isWonderland(level)) return;
        if (event.getCamera().getFluidInCamera() != FogType.NONE) return;

        Vec3 camPos = event.getCamera().getPosition();
        BlockPos camBlock = BlockPos.containing(camPos);
        float outdoor = ClientForestAtmosphere.computeOutdoorFactor(level, camBlock, camPos.y);
        if (outdoor <= 0.10F) return;

        ForestAtmospherePalette.Theme theme = ClientForestAtmosphere.sampleTheme(level, camBlock);
        float auroraWeight = theme.profile().auroraStrength() * outdoor;
        if (auroraWeight <= 0.02F) return;

        float sen = ClientForestAtmosphere.currentSenFactor();
        float time = (level.getGameTime() + event.getPartialTick()) * 0.012F;

        float prevFogStart = RenderSystem.getShaderFogStart();
        float prevFogEnd = RenderSystem.getShaderFogEnd();
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        try {
            Matrix4f mat = poseStack.last().pose();
            float baseAlpha = Mth.clamp(auroraWeight * Mth.lerp(sen, 0.065F, 0.215F), 0.0F, 0.26F);

            // Primary sweeping high-canopy aurora ribbon (visible right through forest canopy gaps)
            drawAuroraRibbon(mat, time, 68.0F, 64.0F, 22.0F, 0.25F, baseAlpha,
                    Mth.lerp(sen, 0.48F, 0.28F), Mth.lerp(sen, 0.40F, 0.86F), Mth.lerp(sen, 0.60F, 1.00F),
                    Mth.lerp(sen, 0.54F, 0.78F), Mth.lerp(sen, 0.26F, 0.44F), Mth.lerp(sen, 0.44F, 1.00F));

            // Secondary zenith-arc ribbon: soft champagne-gold -> fairytale lilac
            if (sen > 0.18F) {
                drawAuroraRibbon(mat, -time * 0.78F + 1.8F, 78.0F, 48.0F, 18.0F, -0.75F, baseAlpha * 0.72F * sen,
                        0.98F, 0.84F, 0.54F,
                        0.72F, 0.52F, 1.00F);
            }
        } finally {
            RenderSystem.setShaderFogStart(prevFogStart);
            RenderSystem.setShaderFogEnd(prevFogEnd);
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            poseStack.popPose();
        }
    }

    private static void drawAuroraRibbon(Matrix4f mat, float time, float baseY, float radius, float curtainHeight,
                                         float yawOffset, float peakAlpha,
                                         float r1, float g1, float b1,
                                         float r2, float g2, float b2) {
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);

        for (int i = 0; i <= RIBBON_SEGMENTS; i++) {
            float u = i / (float) RIBBON_SEGMENTS;
            float angle = yawOffset + (u - 0.5F) * 3.85F;
            float wave = Mth.sin(u * 9.5F + time) * 9.0F + Mth.cos(u * 4.2F - time * 0.7F) * 5.0F;
            float rLocal = radius + wave;
            float x = Mth.sin(angle) * rLocal;
            float z = -Mth.cos(angle) * rLocal;
            float yBottom = baseY + Mth.sin(u * 6.0F + time * 1.1F) * 4.5F;
            float yTop = yBottom + curtainHeight * (0.75F + 0.25F * Mth.cos(u * 7.5F - time));

            // Soft feathered ends & gently undulating brightness along the ribbon
            float endFade = Mth.sin(u * Mth.PI);
            float shimmer = 0.65F + 0.35F * Mth.sin(u * 12.0F + time * 1.4F);
            float alpha = peakAlpha * endFade * endFade * shimmer;

            float colorMix = 0.5F + 0.5F * Mth.sin(u * 5.0F + time * 0.5F);
            float r = Mth.lerp(colorMix, r1, r2);
            float g = Mth.lerp(colorMix, g1, g2);
            float b = Mth.lerp(colorMix, b1, b2);

            buf.vertex(mat, x, yBottom, z).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, x * 1.06F, yTop, z * 1.06F).color(r, g, b, 0.0F).endVertex();
        }
        tess.end();
    }

    private ClientForestSkyOverlay() {}
}
