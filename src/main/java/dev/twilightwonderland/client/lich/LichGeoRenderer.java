package dev.twilightwonderland.client.lich;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.cognitive.CognitiveFormMode;
import dev.twilightwonderland.cognitive.LichCognitivePerception;
import dev.twilightwonderland.combat.lich.LichAction;
import dev.twilightwonderland.combat.lich.LichCombat;
import dev.twilightwonderland.combat.lich.WonderlandLich;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import software.bernie.geckolib.core.object.Color;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import twilightforest.entity.monster.LichMinion;

import java.util.List;

/**
 * Renders {@link WonderlandLich} using the Blockbench {@code lich-runic-berserker} GeckoLib rig,
 * layered with classic Twilight Forest orbiting Fortification Shields, Crimson Lifedrain tethers,
 * Golden Excalibur beam visuals, and the pinned player's blink.
 */
public final class LichGeoRenderer extends GeoEntityRenderer<WonderlandLich> {
    private static final float MODEL_SCALE = 0.58F;
    private static final ResourceLocation WHITE_TEX =
            new ResourceLocation("minecraft", "textures/misc/white.png");
    private static final ResourceLocation SHIELD_TEX =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/wonderland_lich_shield.png");
    private static final ResourceLocation SHIELD_OVERDRIVE_TEX =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/wonderland_lich_shield_overdrive.png");
    private static final ResourceLocation SHIELD_CRACK_1_TEX =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/wonderland_lich_shield_crack_1.png");
    private static final ResourceLocation SHIELD_CRACK_2_TEX =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/wonderland_lich_shield_crack_2.png");

    private final LichPainterSubRenderer painterRenderer = new LichPainterSubRenderer();

    public LichGeoRenderer(EntityRendererProvider.Context context) {
        super(context, new LichGeoModel());
        this.shadowRadius = 0.95F;
    }

    @Override
    public float getMotionAnimThreshold(WonderlandLich animatable) {
        return 0.005F;
    }

    @Override
    public void scaleModelForRender(float widthScale, float heightScale, PoseStack poseStack,
                                       WonderlandLich animatable,
                                       software.bernie.geckolib.cache.object.BakedGeoModel model,
                                       boolean isReRender, float partialTick, int packedLight, int packedOverlay) {
        poseStack.scale(MODEL_SCALE, MODEL_SCALE, MODEL_SCALE);
        super.scaleModelForRender(widthScale, heightScale, poseStack, animatable, model, isReRender,
                partialTick, packedLight, packedOverlay);
    }

    @Override
    public RenderType getRenderType(WonderlandLich animatable, ResourceLocation texture,
                                    MultiBufferSource bufferSource, float partialTick) {
        return animatable.isShadowClone() || animatable.deathTime >= LichAction.DEATH.durationTicks
                ? RenderType.entityTranslucent(texture)
                : RenderType.entityCutoutNoCull(texture);
    }

    // The death clip already animates the fall. GeckoLib's default roll would tip the entire rig sideways.
    @Override
    protected float getDeathMaxRotation(WonderlandLich lich) {
        return 0.0F;
    }

    @Override
    public int getPackedOverlay(WonderlandLich lich, float u) {
        return lich.isDeadOrDying() ? OverlayTexture.NO_OVERLAY : super.getPackedOverlay(lich, u);
    }

    @Override
    public Color getRenderColor(WonderlandLich animatable, float partialTick, int packedLight) {
        if (animatable.isShadowClone()) {
            return Color.ofRGBA(0.55F, 0.35F, 0.88F, 0.48F);
        }
        if (animatable.deathTime >= LichAction.DEATH.durationTicks) {
            float fade = Mth.clampedMap(animatable.deathTime + partialTick,
                    LichAction.DEATH.durationTicks, LichCombat.DEATH_PAINTING_REVEAL_TICK, 1.0F, 0.0F);
            return Color.ofRGBA(1.0F, 1.0F, 1.0F, fade);
        }
        return Color.WHITE;
    }

    @Override
    public void render(WonderlandLich lich, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight) {
        LichCombat combat = lich.twilightWonderland$combat();
        var blink = LichGrabCinematicClient.blinkFor(lich, partialTick);
        if (LichCognitivePerception.formFor(combat.action(), lich.isShadowClone(), blink) == CognitiveFormMode.HUMAN_ONLY) {
            this.shadowRadius = 0.45F;
            float bodyYaw = Mth.rotLerp(partialTick, lich.yBodyRotO, lich.yBodyRot);
            painterRenderer.renderPainter(lich, LichCognitivePerception.ANIM_GRAB_GAZE, true, 1.0F,
                    bodyYaw, partialTick, poseStack, buffers, packedLight);
            return;
        }

        this.shadowRadius = 0.95F;
        super.render(lich, entityYaw, partialTick, poseStack, buffers, packedLight);

        if (!lich.isAlive() || lich.isShadowClone() || combat.isStudioIntro()) {
            return;
        }
        int shields = lich.getShieldStrength();
        if (shields > 0 && combat.action() != LichAction.PARRY_RECOIL
                && combat.action() != LichAction.GRAB_MISS && combat.action() != LichAction.STAGGER) {
            renderOrbitingShields(lich, shields, combat.phase(), combat.shieldBreakHits(), partialTick, poseStack, buffers);
        }
        if (combat.action() == LichAction.EXCALIBUR_BEAM && combat.actionTick() >= 34 && combat.actionTick() <= 72) {
            renderExcaliburBeam(combat, partialTick, poseStack, buffers);
        }
        if (combat.action() == LichAction.RUNE_PLANT_EXTRACT && combat.extractProgress() > 0.0F) {
            renderCrimsonTethers(lich, combat, partialTick, poseStack, buffers);
        }
    }

    @Override
    public boolean shouldRender(WonderlandLich lich, Frustum frustum, double x, double y, double z) {
        // Twilight Forest keeps the entity alive for its reward sequence after the body is gone.
        if (!lich.isShadowClone() && lich.deathTime >= LichCombat.DEATH_PAINTING_REVEAL_TICK) {
            return false;
        }
        if (super.shouldRender(lich, frustum, x, y, z)) {
            return true;
        }
        LichCombat c = lich.twilightWonderland$combat();
        if (c.action() == LichAction.EXCALIBUR_BEAM || c.action() == LichAction.RUNE_PLANT_EXTRACT) {
            AABB expanded = lich.getBoundingBox().inflate(18.0, 4.0, 18.0);
            return frustum.isVisible(expanded);
        }
        return false;
    }

    /** Custom-textured gothic Fortification Shields orbiting the enlarged Wonderland Lich. */
    private void renderOrbitingShields(WonderlandLich lich, int count, int phase, int breakHits,
                                       float partialTick, PoseStack stack, MultiBufferSource buffers) {
        ResourceLocation shieldTex = phase >= 3 ? SHIELD_OVERDRIVE_TEX : SHIELD_TEX;
        VertexConsumer shieldVc = buffers.getBuffer(RenderType.entityTranslucent(shieldTex));
        ResourceLocation crackTex = breakHits >= 2 ? SHIELD_CRACK_2_TEX
                : (breakHits == 1 ? SHIELD_CRACK_1_TEX : null);
        VertexConsumer crackVc = crackTex != null ? buffers.getBuffer(RenderType.entityTranslucent(crackTex)) : null;

        float tickTime = lich.tickCount + partialTick;
        float orbitTime = tickTime * 0.075F;
        float radius = 1.56F;
        float halfExtent = 0.58F;
        float wobblePitch = Mth.cos(tickTime * 0.11F) * 6.5F;
        float wobbleRoll = Mth.sin(tickTime * 0.09F) * 5.0F;
        LichCombat combat = lich.twilightWonderland$combat();

        for (int i = 0; i < count; i++) {
            float angle = orbitTime + (float) (i * (Math.PI * 2.0 / count));
            if (combat.flankOpening()) {
                angle = (float) Math.toRadians(lich.yBodyRot + 90 + (i - (count - 1) * 0.5) * 28);
            } else if (combat.action() == LichAction.EXCALIBUR_BEAM && combat.actionTick() >= 53) {
                angle = (float) Math.toRadians(combat.beamYaw() + 90 + (i - (count - 1) * 0.5) * 56);
            }
            float ox = Mth.cos(angle) * radius;
            float oz = Mth.sin(angle) * radius;
            float oy = 2.02F + Mth.sin(orbitTime * 1.6F + i * 1.35F) * 0.18F;
            float tremor = (crackVc != null && i == 0) ? Mth.sin(tickTime * 2.6F) * 2.2F : 0.0F;

            stack.pushPose();
            stack.translate(ox, oy, oz);
            // Local +Z points radially outward from the Lich; +Y points upward (crown crest at top).
            stack.mulPose(Axis.YP.rotation((float) (Math.PI * 0.5) - angle));
            stack.mulPose(Axis.XP.rotationDegrees(-6.0F + wobblePitch * Mth.cos(i * 1.1F)));
            stack.mulPose(Axis.ZP.rotationDegrees(wobbleRoll * Mth.sin(i * 1.3F) + tremor));

            // Dual-faced shield plate separated along Z (zero Z-fighting, subtle floating thickness).
            drawTexturedShieldQuad(stack, shieldVc, halfExtent, halfExtent, 0.022F, 1.0F, 1.0F, 1.0F, 1.0F);
            if (crackVc != null) {
                drawTexturedShieldQuad(stack, crackVc, halfExtent, halfExtent, 0.028F, 1.0F, 1.0F, 1.0F, 0.96F);
            }
            stack.popPose();
        }
    }

    private void drawTexturedShieldQuad(PoseStack stack, VertexConsumer vc, float halfW, float halfH,
                                        float halfThickness, float r, float g, float b, float a) {
        Matrix4f mat = stack.last().pose();
        Matrix3f norm = stack.last().normal();
        int light = LightTexture.FULL_BRIGHT;
        // Outer face (+Z, facing outward away from the Lich)
        vc.vertex(mat, -halfW, -halfH, halfThickness).color(r, g, b, a).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 0, 1).endVertex();
        vc.vertex(mat, halfW, -halfH, halfThickness).color(r, g, b, a).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 0, 1).endVertex();
        vc.vertex(mat, halfW, halfH, halfThickness).color(r, g, b, a).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 0, 1).endVertex();
        vc.vertex(mat, -halfW, halfH, halfThickness).color(r, g, b, a).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 0, 1).endVertex();
        // Inner face (-Z, facing inward toward the Lich)
        vc.vertex(mat, halfW, -halfH, -halfThickness).color(r, g, b, a).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 0, -1).endVertex();
        vc.vertex(mat, -halfW, -halfH, -halfThickness).color(r, g, b, a).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 0, -1).endVertex();
        vc.vertex(mat, -halfW, halfH, -halfThickness).color(r, g, b, a).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 0, -1).endVertex();
        vc.vertex(mat, halfW, halfH, -halfThickness).color(r, g, b, a).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 0, -1).endVertex();
    }

    private void renderExcaliburBeam(LichCombat combat, float partialTick, PoseStack stack, MultiBufferSource buffers) {
        boolean firing = combat.actionTick() >= 53;
        float length = (float) combat.beamLength();
        if (length <= 0.8F) return;
        float radius = firing ? (0.72F + 0.14F * Mth.sin((combat.actionTick() + partialTick) * 1.6F)) : 0.14F;
        float alpha = firing ? 0.78F : 0.42F;

        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE_TEX));
        stack.pushPose();
        stack.translate(0.0, 1.45, 0.0);
        stack.mulPose(Axis.YP.rotationDegrees(-combat.beamYaw()));
        drawBeamPrism(stack, vc, length, radius, 1.0F, 0.84F, 0.28F, alpha);
        if (firing) {
            drawBeamPrism(stack, vc, length, radius * 0.48F, 1.0F, 0.98F, 0.88F, 0.92F);
        }
        stack.popPose();
    }

    private void drawBeamPrism(PoseStack stack, VertexConsumer vc, float length, float r,
                               float red, float green, float blue, float alpha) {
        Matrix4f mat = stack.last().pose();
        Matrix3f norm = stack.last().normal();
        int light = LightTexture.FULL_BRIGHT;
        // Horizontal + vertical crossed ribbons so beam looks volumetric from every camera angle.
        vc.vertex(mat, -r, 0, 0.8F).color(red, green, blue, alpha).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, r, 0, 0.8F).color(red, green, blue, alpha).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, r, 0, length).color(red, green, blue, alpha * 0.35F).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, -r, 0, length).color(red, green, blue, alpha * 0.35F).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();

        vc.vertex(mat, 0, -r, 0.8F).color(red, green, blue, alpha).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 1, 0, 0).endVertex();
        vc.vertex(mat, 0, r, 0.8F).color(red, green, blue, alpha).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 1, 0, 0).endVertex();
        vc.vertex(mat, 0, r, length).color(red, green, blue, alpha * 0.35F).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 1, 0, 0).endVertex();
        vc.vertex(mat, 0, -r, length).color(red, green, blue, alpha * 0.35F).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 1, 0, 0).endVertex();
    }

    private void renderCrimsonTethers(WonderlandLich lich, LichCombat combat, float partialTick,
                                      PoseStack stack, MultiBufferSource buffers) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE_TEX));
        Vec3 origin = lich.getPosition(partialTick).add(0, 1.1, 0);
        List<LichMinion> minions = lich.level().getEntitiesOfClass(LichMinion.class,
                lich.getBoundingBox().inflate(18.0));
        Matrix4f mat = stack.last().pose();
        Matrix3f norm = stack.last().normal();
        int light = LightTexture.FULL_BRIGHT;
        for (LichMinion m : minions) {
            Vec3 end = m.getPosition(partialTick).add(0, 1.0, 0).subtract(origin);
            float w = 0.09F;
            vc.vertex(mat, -w, 1.1F, 0).color(0.95F, 0.12F, 0.22F, 0.78F).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
            vc.vertex(mat, w, 1.1F, 0).color(0.95F, 0.12F, 0.22F, 0.78F).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
            vc.vertex(mat, (float) end.x + w, (float) end.y + 1.1F, (float) end.z).color(0.95F, 0.12F, 0.22F, 0.55F).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
            vc.vertex(mat, (float) end.x - w, (float) end.y + 1.1F, (float) end.z).color(0.95F, 0.12F, 0.22F, 0.55F).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
        }
    }
}
