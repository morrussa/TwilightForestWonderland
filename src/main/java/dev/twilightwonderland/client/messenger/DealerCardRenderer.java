package dev.twilightwonderland.client.messenger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.twilightwonderland.dealer.DealerCardProjectile;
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
 * Renders spinning razor playing cards (crimson normal vs. luminous gilded Trump Cards).
 * Gilded Trump Cards project an unmistakably readable pulsing gold parry halo so players
 * immediately recognize them as deflectable counterplay projectiles.
 */
final class DealerCardRenderer extends EntityRenderer<DealerCardProjectile> {
    private static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/misc/white.png");

    DealerCardRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(DealerCardProjectile card, float yaw, float partial, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        float t = card.tickCount + partial;
        boolean golden = card.isGolden();
        boolean deflected = card.isDeflected();
        float hw = golden ? 0.25F : 0.18F;
        float hl = golden ? 0.35F : 0.26F;

        pose.pushPose();
        pose.translate(0.0, 0.18, 0.0);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(WHITE));

        // Gilded Trump Card pulsing parry aura ring (instant visual telegraph!)
        if (golden) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-t * 14.0F));
            float pulse = 0.88F + 0.16F * Mth.sin(t * 0.55F);
            float haloR = (deflected ? 0.52F : 0.44F) * pulse;
            drawHaloRing(vc, pose.last().pose(), pose.last().normal(), haloR - 0.045F, haloR, 14,
                    255, deflected ? 250 : 216, deflected ? 190 : 88, deflected ? 235 : 180);
            pose.popPose();
        }

        pose.mulPose(Axis.YP.rotationDegrees(t * (golden ? 28.0F : 36.0F)));
        pose.mulPose(Axis.XP.rotationDegrees(golden ? 14.0F : 5.0F));

        Matrix4f mat = pose.last().pose();
        Matrix3f norm = pose.last().normal();

        // Outer metallic border
        int or = deflected ? 255 : (golden ? 255 : 155);
        int og = deflected ? 245 : (golden ? 198 : 26);
        int ob = deflected ? 175 : (golden ? 70 : 42);
        drawCardQuad(vc, mat, norm, hw + 0.025F, hl + 0.025F, 0.0F, or, og, ob, 245);

        // Card face (ivory for crimson card, bright gold for Trump Card, white-gold when deflected)
        int br = deflected ? 255 : (golden ? 255 : 240);
        int bg = deflected ? 250 : (golden ? 228 : 226);
        int bb = deflected ? 210 : (golden ? 132 : 200);
        drawCardQuad(vc, mat, norm, hw, hl, 0.005F, br, bg, bb, 250);
        drawCardQuad(vc, mat, norm, hw, hl, -0.005F, br, bg, bb, 250);

        // Rotated inner diamond pip (true 45-degree playing card suit diamond)
        int pr = deflected ? 255 : 205;
        int pg = deflected ? 205 : 24;
        int pb = deflected ? 85 : 46;
        drawDiamondPip(vc, mat, norm, hw * 0.55F, hl * 0.42F, 0.011F, pr, pg, pb, 255);
        drawDiamondPip(vc, mat, norm, hw * 0.55F, hl * 0.42F, -0.011F, pr, pg, pb, 255);

        pose.popPose();
        super.render(card, yaw, partial, pose, buffers, light);
    }

    private static void drawCardQuad(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                     float hw, float hl, float y, int r, int g, int b, int a) {
        vc.vertex(mat, -hw, y, -hl).color(r, g, b, a).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, hw, y, -hl).color(r, g, b, a).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, hw, y, hl).color(r, g, b, a).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, -hw, y, hl).color(r, g, b, a).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();

        vc.vertex(mat, -hw, y, -hl).color(r, g, b, a).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        vc.vertex(mat, -hw, y, hl).color(r, g, b, a).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        vc.vertex(mat, hw, y, hl).color(r, g, b, a).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        vc.vertex(mat, hw, y, -hl).color(r, g, b, a).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
    }

    private static void drawDiamondPip(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                       float rx, float rz, float y, int r, int g, int b, int a) {
        vc.vertex(mat, 0, y, -rz).color(r, g, b, a).uv(0.5F, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, rx, y, 0).color(r, g, b, a).uv(1, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, 0, y, rz).color(r, g, b, a).uv(0.5F, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, -rx, y, 0).color(r, g, b, a).uv(0, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();

        vc.vertex(mat, 0, y, -rz).color(r, g, b, a).uv(0.5F, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        vc.vertex(mat, -rx, y, 0).color(r, g, b, a).uv(0, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        vc.vertex(mat, 0, y, rz).color(r, g, b, a).uv(0.5F, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        vc.vertex(mat, rx, y, 0).color(r, g, b, a).uv(1, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
    }

    private static void drawHaloRing(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                     float rIn, float rOut, int segs, int cr, int cg, int cb, int ca) {
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (i * Math.PI * 2.0 / segs);
            float a1 = (float) ((i + 1) * Math.PI * 2.0 / segs);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            vc.vertex(mat, c0 * rIn, 0, s0 * rIn).color(cr, cg, cb, ca).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
            vc.vertex(mat, c0 * rOut, 0, s0 * rOut).color(cr, cg, cb, ca).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
            vc.vertex(mat, c1 * rOut, 0, s1 * rOut).color(cr, cg, cb, ca).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
            vc.vertex(mat, c1 * rIn, 0, s1 * rIn).color(cr, cg, cb, ca).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();

            vc.vertex(mat, c0 * rIn, 0, s0 * rIn).color(cr, cg, cb, ca).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
            vc.vertex(mat, c1 * rIn, 0, s1 * rIn).color(cr, cg, cb, ca).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
            vc.vertex(mat, c1 * rOut, 0, s1 * rOut).color(cr, cg, cb, ca).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
            vc.vertex(mat, c0 * rOut, 0, s0 * rOut).color(cr, cg, cb, ca).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        }
    }

    @Override
    public ResourceLocation getTextureLocation(DealerCardProjectile entity) {
        return WHITE;
    }
}
