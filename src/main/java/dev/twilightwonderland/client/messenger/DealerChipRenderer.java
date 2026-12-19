package dev.twilightwonderland.client.messenger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.twilightwonderland.dealer.DealerChipEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Renders glowing ticking roulette chip mines with an outer blast boundary ring,
 * an expanding inner fuse sweep, and a rising vertical beacon so players can
 * either step out of the 2.6-block radius or strike the chip to cash it in.
 */
final class DealerChipRenderer extends EntityRenderer<DealerChipEntity> {
    private static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/misc/white.png");
    private static final float BLAST_RADIUS = 2.6F;

    DealerChipRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(DealerChipEntity chip, float yaw, float partial, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        float t = chip.tickCount + partial;
        float progress = chip.fuseProgress();
        float pulse = 0.65F + 0.35F * Mth.sin(t * (0.45F + progress * 1.35F));

        pose.pushPose();
        pose.translate(0.0, 0.05, 0.0);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(WHITE));

        // 1. Center octagonal gilded/crimson casino chip disc (bobs faster as fuse peaks)
        pose.pushPose();
        pose.translate(0.0, 0.03 + 0.05 * Mth.sin(t * (0.35F + progress * 0.65F)), 0.0);
        pose.mulPose(Axis.YP.rotationDegrees(t * (7.0F + progress * 14.0F)));
        Matrix4f discMat = pose.last().pose();
        Matrix3f discNorm = pose.last().normal();
        drawRing(vc, discMat, discNorm, 0.0F, 0.22F, 12, 245, Math.round(202 * (1.0F - progress * 0.45F)), 82, 245);
        drawRing(vc, discMat, discNorm, 0.22F, 0.30F, 12, 196, 28, 52, 245);
        pose.popPose();

        // 2. Subtle vertical golden shimmer beacon (makes chips easy to spot & melee/shoot in grass)
        float pillarH = 0.55F + progress * 0.65F;
        int pillarA = Mth.clamp(Math.round(pulse * (75 + progress * 90)), 30, 175);
        drawBeaconCross(vc, pose.last().pose(), pose.last().normal(), 0.075F, pillarH,
                255, Math.round(210 * (1.0F - progress * 0.5F)), 92, pillarA);

        // 3. Static true blast-radius perimeter ring (2.6 blocks — exact telegraph of danger zone!)
        Matrix4f floorMat = pose.last().pose();
        Matrix3f floorNorm = pose.last().normal();
        int rimA = Mth.clamp(Math.round((0.35F + 0.45F * progress) * 185), 40, 210);
        drawRing(vc, floorMat, floorNorm, BLAST_RADIUS - 0.06F, BLAST_RADIUS, 28, 220, 42, 62, rimA);

        // 4. Expanding inner detonation sweep ring converging onto the 2.6-block perimeter
        float innerR = 0.38F + progress * (BLAST_RADIUS - 0.42F);
        int fillA = Mth.clamp(Math.round(pulse * (110 + progress * 120)), 40, 235);
        drawRing(vc, floorMat, floorNorm, Math.max(0.32F, innerR - 0.12F), innerR, 24,
                255, Math.round(165 * (1.0F - progress * 0.85F)), 68, fillA);

        pose.popPose();
        super.render(chip, yaw, partial, pose, buffers, light);
    }

    private static void drawBeaconCross(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                        float halfW, float h, int r, int g, int b, int a) {
        drawVerticalStrip(vc, mat, norm, -halfW, 0, halfW, 0, h, r, g, b, a);
        drawVerticalStrip(vc, mat, norm, 0, -halfW, 0, halfW, h, r, g, b, a);
    }

    private static void drawVerticalStrip(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                          float x0, float z0, float x1, float z1, float h,
                                          int r, int g, int b, int a) {
        vc.vertex(mat, x0, 0, z0).color(r, g, b, a).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x1, 0, z1).color(r, g, b, a).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x1, h, z1).color(r, g, b, 0).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x0, h, z0).color(r, g, b, 0).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();

        vc.vertex(mat, x0, 0, z0).color(r, g, b, a).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x0, h, z0).color(r, g, b, 0).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x1, h, z1).color(r, g, b, 0).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x1, 0, z1).color(r, g, b, a).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
    }

    private static void drawRing(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                 float rIn, float rOut, int segs, int cr, int cg, int cb, int ca) {
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (i * Math.PI * 2.0 / segs);
            float a1 = (float) ((i + 1) * Math.PI * 2.0 / segs);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            vc.vertex(mat, c0 * rIn, 0, s0 * rIn).color(cr, cg, cb, ca).uv(0, 0)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
            vc.vertex(mat, c0 * rOut, 0, s0 * rOut).color(cr, cg, cb, ca).uv(1, 0)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
            vc.vertex(mat, c1 * rOut, 0, s1 * rOut).color(cr, cg, cb, ca).uv(1, 1)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
            vc.vertex(mat, c1 * rIn, 0, s1 * rIn).color(cr, cg, cb, ca).uv(0, 1)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();

            vc.vertex(mat, c0 * rIn, 0, s0 * rIn).color(cr, cg, cb, ca).uv(0, 0)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
            vc.vertex(mat, c1 * rIn, 0, s1 * rIn).color(cr, cg, cb, ca).uv(0, 1)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
            vc.vertex(mat, c1 * rOut, 0, s1 * rOut).color(cr, cg, cb, ca).uv(1, 1)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
            vc.vertex(mat, c0 * rOut, 0, s0 * rOut).color(cr, cg, cb, ca).uv(1, 0)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        }
    }

    @Override
    public ResourceLocation getTextureLocation(DealerChipEntity entity) {
        return WHITE;
    }
}
