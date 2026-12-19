package dev.twilightwonderland.client.messenger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.dealer.DealerBulletProjectile;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Renders luminous dual-layer cursed revolver tracer bullets fired by {@link dev.twilightwonderland.dealer.DealerBoss},
 * featuring a double-sided outer crimson/gold ribbon, a white-hot core streak, and a glowing lead slug tip.
 */
final class DealerBulletRenderer extends EntityRenderer<DealerBulletProjectile> {
    private static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/misc/white.png");

    DealerBulletRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(DealerBulletProjectile bullet, float yaw, float partial, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        Vec3 vel = bullet.getDeltaMovement();
        Vec3 dir = vel.lengthSqr() > 1e-5 ? vel.normalize() : new Vec3(0, 0, 1);
        boolean golden = bullet.isGoldenWager();
        float halfW = golden ? 0.095F : 0.062F;
        float coreW = halfW * 0.42F;
        float tailLen = golden ? 1.75F : 1.15F;
        int cr = 255;
        int cg = golden ? 215 : 78;
        int cb = golden ? 96 : 96;

        Vec3 perp1 = dir.cross(new Vec3(0, 1, 0));
        if (perp1.lengthSqr() < 1e-4) perp1 = new Vec3(1, 0, 0);
        perp1 = perp1.normalize();
        Vec3 perp2 = dir.cross(perp1).normalize();
        Vec3 tail = dir.scale(-tailLen);

        pose.pushPose();
        pose.translate(0.0, 0.16, 0.0);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        Matrix4f mat = pose.last().pose();
        Matrix3f norm = pose.last().normal();

        // Outer luminous cursed aura (double-sided)
        drawStreak(vc, mat, norm, Vec3.ZERO, tail, perp1.scale(halfW), cr, cg, cb, 220);
        drawStreak(vc, mat, norm, Vec3.ZERO, tail, perp2.scale(halfW), cr, cg, cb, 220);
        // Inner white-hot tracer core
        drawStreak(vc, mat, norm, dir.scale(0.08), tail.scale(0.75), perp1.scale(coreW), 255, 250, 232, 255);
        drawStreak(vc, mat, norm, dir.scale(0.08), tail.scale(0.75), perp2.scale(coreW), 255, 250, 232, 255);

        pose.popPose();
        super.render(bullet, yaw, partial, pose, buffers, light);
    }

    private static void drawStreak(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                   Vec3 head, Vec3 tail, Vec3 half, int r, int g, int b, int aHead) {
        Vec3 h1 = head.add(half), h2 = head.subtract(half);
        Vec3 t1 = tail.add(half.scale(0.28)), t2 = tail.subtract(half.scale(0.28));
        int aTail = Math.max(12, aHead / 10);
        vc.vertex(mat, (float) h1.x, (float) h1.y, (float) h1.z).color(r, g, b, aHead).uv(0, 0)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, (float) h2.x, (float) h2.y, (float) h2.z).color(r, g, b, aHead).uv(0, 1)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, (float) t2.x, (float) t2.y, (float) t2.z).color(r, g, b, aTail).uv(1, 1)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, (float) t1.x, (float) t1.y, (float) t1.z).color(r, g, b, aTail).uv(1, 0)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();

        vc.vertex(mat, (float) h1.x, (float) h1.y, (float) h1.z).color(r, g, b, aHead).uv(0, 0)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        vc.vertex(mat, (float) t1.x, (float) t1.y, (float) t1.z).color(r, g, b, aTail).uv(1, 0)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        vc.vertex(mat, (float) t2.x, (float) t2.y, (float) t2.z).color(r, g, b, aTail).uv(1, 1)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        vc.vertex(mat, (float) h2.x, (float) h2.y, (float) h2.z).color(r, g, b, aHead).uv(0, 1)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(DealerBulletProjectile entity) {
        return WHITE;
    }
}
