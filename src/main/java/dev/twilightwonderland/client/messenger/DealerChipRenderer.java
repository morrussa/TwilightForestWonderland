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

/** Renders glowing ticking roulette chip mines with an expanding crimson-gold detonation ring. */
final class DealerChipRenderer extends EntityRenderer<DealerChipEntity> {
    private static final ResourceLocation WHITE = new ResourceLocation("minecraft", "textures/misc/white.png");

    DealerChipRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(DealerChipEntity chip, float yaw, float partial, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        float t = chip.tickCount + partial;
        float progress = chip.fuseProgress();
        float pulse = 0.65F + 0.35F * Mth.sin(t * (0.45F + progress * 1.15F));

        pose.pushPose();
        pose.translate(0.0, 0.05, 0.0);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(WHITE));

        // Center octagonal golden/crimson roulette chip disc
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(t * 7.0F));
        Matrix4f mat = pose.last().pose();
        Matrix3f norm = pose.last().normal();
        drawRing(vc, mat, norm, 0.0F, 0.24F, 12, 238, Math.round(188 * (1.0F - progress * 0.45F)), 76, 240);
        drawRing(vc, mat, norm, 0.24F, 0.30F, 12, 185, 28, 52, 240);
        pose.popPose();

        // Expanding blast warning ring
        float outerR = 0.55F + progress * 2.05F;
        int alpha = Mth.clamp(Math.round(pulse * (120 + progress * 110)), 40, 235);
        drawRing(vc, pose.last().pose(), pose.last().normal(), outerR - 0.08F, outerR, 20,
                255, Math.round(140 * (1.0F - progress)), 64, alpha);

        pose.popPose();
        super.render(chip, yaw, partial, pose, buffers, light);
    }

    private static void drawRing(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                 float rIn, float rOut, int segs, int cr, int cg, int cb, int ca) {
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (i * Math.PI * 2.0 / segs);
            float a1 = (float) ((i + 1) * Math.PI * 2.0 / segs);
            vc.vertex(mat, Mth.cos(a0) * rIn, 0, Mth.sin(a0) * rIn).color(cr, cg, cb, ca).uv(0, 0)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
            vc.vertex(mat, Mth.cos(a0) * rOut, 0, Mth.sin(a0) * rOut).color(cr, cg, cb, ca).uv(1, 0)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
            vc.vertex(mat, Mth.cos(a1) * rOut, 0, Mth.sin(a1) * rOut).color(cr, cg, cb, ca).uv(1, 1)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
            vc.vertex(mat, Mth.cos(a1) * rIn, 0, Mth.sin(a1) * rIn).color(cr, cg, cb, ca).uv(0, 1)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        }
    }

    @Override
    public ResourceLocation getTextureLocation(DealerChipEntity entity) {
        return WHITE;
    }
}
