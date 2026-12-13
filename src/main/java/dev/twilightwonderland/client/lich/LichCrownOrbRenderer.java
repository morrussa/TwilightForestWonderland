package dev.twilightwonderland.client.lich;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.twilightwonderland.combat.lich.LichCrownOrb;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** Renders {@link LichCrownOrb} as a bright spinning runic crystal (violet/cyan normally, gold when deflected). */
public final class LichCrownOrbRenderer extends EntityRenderer<LichCrownOrb> {
    private static final ResourceLocation WHITE_TEX =
            new ResourceLocation("minecraft", "textures/misc/white.png");

    public LichCrownOrbRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(LichCrownOrb entity) {
        return WHITE_TEX;
    }

    @Override
    public void render(LichCrownOrb orb, float yaw, float partialTick, PoseStack stack,
                       MultiBufferSource buffers, int packedLight) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE_TEX));
        float spin = (orb.tickCount + partialTick) * 14.0F;
        boolean deflected = orb.isDeflected();
        boolean counter = orb.isCounterOrb();

        float r = deflected ? 1.0F : (counter ? 0.30F : 0.72F);
        float g = deflected ? 0.88F : (counter ? 0.92F : 0.30F);
        float b = deflected ? 0.25F : (counter ? 1.0F : 1.0F);
        float size = deflected ? 0.42F : (counter ? 0.40F : 0.32F);

        stack.pushPose();
        stack.translate(0, 0.35, 0);
        stack.mulPose(Axis.YP.rotationDegrees(spin));
        stack.mulPose(Axis.XP.rotationDegrees(spin * 0.7F));
        drawCube(stack, vc, size, r, g, b, 0.82F);
        drawCube(stack, vc, size * 0.55F, 1.0F, 1.0F, 1.0F, 0.95F);
        stack.popPose();
        super.render(orb, yaw, partialTick, stack, buffers, packedLight);
    }

    private static void drawCube(PoseStack stack, VertexConsumer vc, float s,
                                 float r, float g, float b, float a) {
        Matrix4f m = stack.last().pose();
        Matrix3f n = stack.last().normal();
        int l = LightTexture.FULL_BRIGHT;
        quad(vc, m, n, l, r, g, b, a, -s, -s, s, s, -s, s, s, s, s, -s, s, s, 0, 0, 1);
        quad(vc, m, n, l, r, g, b, a, s, -s, -s, -s, -s, -s, -s, s, -s, s, s, -s, 0, 0, -1);
        quad(vc, m, n, l, r, g, b, a, s, -s, s, s, -s, -s, s, s, -s, s, s, s, 1, 0, 0);
        quad(vc, m, n, l, r, g, b, a, -s, -s, -s, -s, -s, s, -s, s, s, -s, s, -s, -1, 0, 0);
        quad(vc, m, n, l, r, g, b, a, -s, s, s, s, s, s, s, s, -s, -s, s, -s, 0, 1, 0);
        quad(vc, m, n, l, r, g, b, a, -s, -s, -s, s, -s, -s, s, -s, s, -s, -s, s, 0, -1, 0);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, int l,
                             float r, float g, float b, float a,
                             float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float x4, float y4, float z4,
                             float nx, float ny, float nz) {
        vc.vertex(m, x1, y1, z1).color(r, g, b, a).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(l).normal(n, nx, ny, nz).endVertex();
        vc.vertex(m, x2, y2, z2).color(r, g, b, a).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(l).normal(n, nx, ny, nz).endVertex();
        vc.vertex(m, x3, y3, z3).color(r, g, b, a).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(l).normal(n, nx, ny, nz).endVertex();
        vc.vertex(m, x4, y4, z4).color(r, g, b, a).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(l).normal(n, nx, ny, nz).endVertex();
    }
}
