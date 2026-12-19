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
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** Renders spinning razor playing cards (crimson normal vs. luminous gilded Trump Cards). */
final class DealerCardRenderer extends EntityRenderer<DealerCardProjectile> {
    private static final ResourceLocation WHITE = new ResourceLocation("minecraft", "textures/misc/white.png");

    DealerCardRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(DealerCardProjectile card, float yaw, float partial, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        float t = card.tickCount + partial;
        boolean golden = card.isGolden();
        boolean deflected = card.isDeflected();
        float hw = golden ? 0.24F : 0.18F;
        float hl = golden ? 0.34F : 0.26F;

        pose.pushPose();
        pose.translate(0.0, 0.18, 0.0);
        pose.mulPose(Axis.YP.rotationDegrees(t * (golden ? 28.0F : 36.0F)));
        pose.mulPose(Axis.XP.rotationDegrees(golden ? 12.0F : 4.0F));

        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        Matrix4f mat = pose.last().pose();
        Matrix3f norm = pose.last().normal();

        // Card body (warm ivory for crimson card, radiant gold for Trump Card, white-gold when deflected)
        int br = deflected ? 255 : (golden ? 255 : 238);
        int bg = deflected ? 248 : (golden ? 214 : 224);
        int bb = deflected ? 175 : (golden ? 96 : 196);
        drawCardQuad(vc, mat, norm, hw, hl, 0.0F, br, bg, bb, 245);

        // Inner crimson diamond pip
        int pr = deflected ? 255 : 196;
        int pg = deflected ? 210 : 28;
        int pb = deflected ? 90 : 48;
        drawCardQuad(vc, mat, norm, hw * 0.48F, hl * 0.45F, 0.008F, pr, pg, pb, 255);
        drawCardQuad(vc, mat, norm, hw * 0.48F, hl * 0.45F, -0.008F, pr, pg, pb, 255);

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

    @Override
    public ResourceLocation getTextureLocation(DealerCardProjectile entity) {
        return WHITE;
    }
}
