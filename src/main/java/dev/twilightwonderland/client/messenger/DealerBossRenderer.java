package dev.twilightwonderland.client.messenger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.dealer.DealerBoss;
import dev.twilightwonderland.dealer.DealerBossAction;
import dev.twilightwonderland.dealer.DealerBossCombat;
import dev.twilightwonderland.sen.ClientSen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * Renders {@link DealerBoss} with dual-SEN textures (grinning void vs. 115 Ward bandaged face),
 * plus floating 6-chamber brass/crimson cylinder markers behind his shoulders, aim-telegraph beams,
 * and the Phase 2 Devil's Wager spinning floor roulette ring.
 */
final class DealerBossRenderer extends GeoEntityRenderer<DealerBoss> {
    private static final ResourceLocation MODEL = id("geo/dealer_boss.geo.json");
    private static final ResourceLocation MOTION = id("animations/dealer_boss.animation.json");
    private static final ResourceLocation NORMAL = id("textures/entity/dealer.png");
    private static final ResourceLocation WARD = id("textures/entity/dealer_ward.png");
    private static final ResourceLocation WHITE = new ResourceLocation("minecraft", "textures/misc/white.png");

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, path);
    }

    DealerBossRenderer(EntityRendererProvider.Context context) {
        super(context, new GeoModel<>() {
            @Override public ResourceLocation getModelResource(DealerBoss entity) { return MODEL; }
            @Override public ResourceLocation getAnimationResource(DealerBoss entity) { return MOTION; }
            @Override public ResourceLocation getTextureResource(DealerBoss entity) {
                return ClientSen.get() <= WonderlandConfig.LOW_SEN_THRESHOLD.get() ? WARD : NORMAL;
            }
        });
        this.shadowRadius = 0.55F;
    }

    @Override
    public void render(DealerBoss boss, float entityYaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int packedLight) {
        super.render(boss, entityYaw, partialTick, pose, buffers, packedLight);
        if (!boss.isAlive()) return;
        DealerBossCombat combat = boss.combat();
        float time = boss.tickCount + partialTick;

        // 1. Orbiting 6-chamber brass/crimson halo behind shoulders (visually readable ammo tracker)
        renderChamberHalo(boss, combat, time, pose, buffers);

        // 2. Luminous laser-thin telegraph sight line when aiming a revolver draw or Devil's Wager
        if (combat.isAiming()) {
            renderAimBeam(boss, combat, time, pose, buffers);
        }

        // 3. Phase 2 Devil's Wager rotating 6-slot crimson-gold roulette ring on the floor
        if (combat.action() == DealerBossAction.DEVILS_WAGER && combat.wagerProgress() > 0.01F) {
            renderWagerRing(combat.wagerProgress(), time, pose, buffers);
        }
    }

    private void renderChamberHalo(DealerBoss boss, DealerBossCombat combat, float time,
                                   PoseStack pose, MultiBufferSource buffers) {
        int remaining = combat.remainingChambers();
        int phase = combat.phase();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        pose.pushPose();
        pose.translate(0.0, 1.85, 0.0);
        pose.mulPose(Axis.YP.rotationDegrees(-boss.yBodyRot));
        pose.translate(0.0, 0.0, -0.58);
        float spin = time * (phase >= 2 ? 0.075F : 0.045F);
        float ringR = 0.52F;
        for (int i = 0; i < 6; i++) {
            boolean loaded = i < remaining;
            float angle = spin + (float) (i * (Math.PI * 2.0 / 6.0));
            float x = Mth.cos(angle) * ringR;
            float y = Mth.sin(angle) * ringR;
            pose.pushPose();
            pose.translate(x, y, 0.0);
            pose.mulPose(Axis.ZP.rotationDegrees(time * 3.0F + i * 60.0F));
            float r = loaded ? 0.075F : 0.045F;
            int cr = loaded ? (phase >= 2 ? 255 : 242) : 110;
            int cg = loaded ? (phase >= 2 ? 120 : 198) : 28;
            int cb = loaded ? (phase >= 2 ? 72 : 108) : 46;
            int ca = loaded ? 230 : 115;
            drawDoubleSidedDiamond(pose, vc, r, cr, cg, cb, ca);
            pose.popPose();
        }
        pose.popPose();
    }

    private void renderAimBeam(DealerBoss boss, DealerBossCombat combat, float time,
                               PoseStack pose, MultiBufferSource buffers) {
        boolean wager = combat.action() == DealerBossAction.DEVILS_WAGER;
        Vec3 dir = Vec3.directionFromRotation(combat.aimPitch(), combat.aimYaw()).normalize();
        float length = wager ? 20.0F : 15.0F;
        float pulse = 0.72F + 0.28F * Mth.sin(time * (wager ? 0.85F : 0.45F));
        float halfW = (wager ? 0.042F : 0.022F) * (wager && combat.wagerProgress() > 0.82F ? 1.8F : 1.0F);
        int cr = 255;
        int cg = wager ? (combat.wagerProgress() > 0.82F ? 245 : 196) : 76;
        int cb = wager ? (combat.wagerProgress() > 0.82F ? 190 : 84) : 92;
        int ca = Mth.clamp(Math.round(pulse * (wager ? 225 : 165)), 40, 240);

        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        pose.pushPose();
        pose.translate(0.0, 1.75, 0.0);
        Vec3 end = dir.scale(length);
        Vec3 perp1 = dir.cross(new Vec3(0, 1, 0));
        if (perp1.lengthSqr() < 1e-4) perp1 = new Vec3(1, 0, 0);
        perp1 = perp1.normalize().scale(halfW);
        Vec3 perp2 = dir.cross(perp1).normalize().scale(halfW);
        Matrix4f mat = pose.last().pose();
        Matrix3f norm = pose.last().normal();
        drawRibbon(vc, mat, norm, Vec3.ZERO, end, perp1, cr, cg, cb, ca);
        drawRibbon(vc, mat, norm, Vec3.ZERO, end, perp2, cr, cg, cb, ca);
        pose.popPose();
    }

    private void renderWagerRing(float progress, float time, PoseStack pose, MultiBufferSource buffers) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        pose.pushPose();
        pose.translate(0.0, 0.06, 0.0);
        pose.mulPose(Axis.YP.rotationDegrees(time * (3.0F + progress * 8.0F)));
        Matrix4f mat = pose.last().pose();
        Matrix3f norm = pose.last().normal();
        float outerR = 2.65F;
        float innerR = 2.42F;
        int segs = 24;
        int alpha = Mth.clamp(Math.round((0.45F + 0.45F * progress) * 235), 40, 240);
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (i * Math.PI * 2.0 / segs);
            float a1 = (float) ((i + 1) * Math.PI * 2.0 / segs);
            boolean slot = (i % 4 == 0);
            int cr = slot ? 255 : 195;
            int cg = slot ? 205 : 32;
            int cb = slot ? 95 : 54;
            quadXZ(vc, mat, norm,
                    Mth.cos(a0) * innerR, Mth.sin(a0) * innerR,
                    Mth.cos(a0) * outerR, Mth.sin(a0) * outerR,
                    Mth.cos(a1) * outerR, Mth.sin(a1) * outerR,
                    Mth.cos(a1) * innerR, Mth.sin(a1) * innerR,
                    cr, cg, cb, alpha);
        }
        pose.popPose();
    }

    private static void drawDoubleSidedDiamond(PoseStack pose, VertexConsumer vc, float r, int cr, int cg, int cb, int ca) {
        Matrix4f mat = pose.last().pose();
        Matrix3f norm = pose.last().normal();
        vc.vertex(mat, 0, r, 0).color(cr, cg, cb, ca).uv(0.5F, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, 1).endVertex();
        vc.vertex(mat, r, 0, 0).color(cr, cg, cb, ca).uv(1, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, 1).endVertex();
        vc.vertex(mat, 0, -r, 0).color(cr, cg, cb, ca).uv(0.5F, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, 1).endVertex();
        vc.vertex(mat, -r, 0, 0).color(cr, cg, cb, ca).uv(0, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, 1).endVertex();

        vc.vertex(mat, 0, r, 0).color(cr, cg, cb, ca).uv(0.5F, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, -1).endVertex();
        vc.vertex(mat, -r, 0, 0).color(cr, cg, cb, ca).uv(0, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, -1).endVertex();
        vc.vertex(mat, 0, -r, 0).color(cr, cg, cb, ca).uv(0.5F, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, -1).endVertex();
        vc.vertex(mat, r, 0, 0).color(cr, cg, cb, ca).uv(1, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, -1).endVertex();
    }

    private static void drawRibbon(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                   Vec3 a, Vec3 b, Vec3 half, int cr, int cg, int cb, int ca) {
        Vec3 a1 = a.add(half), a2 = a.subtract(half);
        Vec3 b1 = b.add(half), b2 = b.subtract(half);
        vc.vertex(mat, (float) a1.x, (float) a1.y, (float) a1.z).color(cr, cg, cb, ca).uv(0, 0)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, (float) a2.x, (float) a2.y, (float) a2.z).color(cr, cg, cb, ca).uv(0, 1)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, (float) b2.x, (float) b2.y, (float) b2.z).color(cr, cg, cb, ca / 4).uv(1, 1)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, (float) b1.x, (float) b1.y, (float) b1.z).color(cr, cg, cb, ca / 4).uv(1, 0)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
    }

    private static void quadXZ(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                               float x0, float z0, float x1, float z1, float x2, float z2, float x3, float z3,
                               int cr, int cg, int cb, int ca) {
        vc.vertex(mat, x0, 0, z0).color(cr, cg, cb, ca).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x1, 0, z1).color(cr, cg, cb, ca).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x2, 0, z2).color(cr, cg, cb, ca).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x3, 0, z3).color(cr, cg, cb, ca).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
    }
}
