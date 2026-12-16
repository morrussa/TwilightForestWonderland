package dev.twilightwonderland.client.lake;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * First-person White Rabbit lace-sleeved arms ({@code rabbit_messenger_maiden_arm.geo.json}) with
 * unstretched analytic Law-of-Cosines two-bone IK and exact Hand-FOV projection compensation.
 *
 * <p>Because Minecraft renders first-person hands with a fixed ~70° hand FOV while the world camera
 * zooms dynamically, compensating the screen-space XY projection keeps both palms pixel-locked onto
 * the victim's actual throat flanks at natural 1:1 arm length — eliminating both arm stretching and
 * the "choking thin air" optical gap.
 */
public final class PastRabbitStrangleArms {
    public static final PastRabbitStrangleArms INSTANCE = new PastRabbitStrangleArms();

    private static final ResourceLocation ARM_MODEL =
            new ResourceLocation(TwilightWonderland.MOD_ID, "geo/rabbit_messenger_maiden_arm.geo.json");
    private static final ResourceLocation ARM_TEXTURE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/rabbit_messenger_maiden.png");
    private static final ResourceLocation ARM_ANIMATION =
            new ResourceLocation(TwilightWonderland.MOD_ID, "animations/rabbit_messenger_maiden.animation.json");

    /** Vanilla first-person hand pass FOV (70° in GameRenderer.renderItemInHand). */
    private static final float HAND_PASS_FOV_DEG = 70.0F;
    /** Natural upper arm length (pivot 0 -> forearm pivot -4.8) in blocks at 1:1 scale. */
    private static final float UPPER_LEN = 0.300F;
    /** Natural forearm + mitten length (forearm pivot -4.8 -> palm centre -12.45) in blocks at 1:1 scale. */
    private static final float FORE_LEN = 0.478F;
    private static final float MAX_REACH = UPPER_LEN + FORE_LEN - 0.012F;
    private static final float MIN_REACH = (FORE_LEN - UPPER_LEN) + 0.080F;

    private final ArmRenderer renderer = new ArmRenderer();
    private final ArmAnimatable animatable = new ArmAnimatable();

    private PastRabbitStrangleArms() {}

    /**
     * Renders both unstretched articulated vessel arms into the camera-space hand buffer.
     *
     * @param poseStack   RenderHandEvent pose stack (view space, +x right, +y up, -z forward)
     * @param throatX     throat-centre x in world camera view space
     * @param throatY     throat-centre y in world camera view space
     * @param throatZ     throat-centre z in world camera view space (negative distance)
     * @param worldFovDeg active world camera FOV in degrees (for exact hand-pass projection matching)
     */
    public void renderBoth(PoseStack poseStack, MultiBufferSource buffers, int packedLight,
                           float throatX, float throatY, float throatZ, float aspect,
                           float worldFovDeg, float time,
                           PastRabbitStrangleTimeline.ArmPose left, PastRabbitStrangleTimeline.ArmPose right,
                           float tremorX, float tremorY, float warmTint) {
        // Match the 70° hand-pass projection to the zoomed world-camera projection so palms stay
        // pixel-locked to her actual neck on screen instead of drifting inward/outward with FOV.
        float clampedWorldFov = Mth.clamp(worldFovDeg, 35.0F, 115.0F);
        float projRatio = Mth.clamp((float) (Math.tan(Math.toRadians(HAND_PASS_FOV_DEG * 0.5D))
                / Math.tan(Math.toRadians(clampedWorldFov * 0.5D))), 0.85F, 1.15F);

        float pThroatX = throatX * projRatio;
        float pThroatY = throatY * projRatio;
        float pThroatZ = throatZ;

        float aspectScale = Mth.clamp(aspect / 1.777F, 0.70F, 1.38F);
        // Natural anatomical shoulder anchors just below & beside the player's camera
        float shoulderX = 0.410F * aspectScale;
        float shoulderY = -0.415F;
        float shoulderZ = -0.060F;

        drawArm(poseStack, buffers, packedLight, true,
                shoulderX, shoulderY, shoulderZ,
                (throatX + right.x() + tremorX) * projRatio,
                (throatY + right.y() + tremorY) * projRatio,
                throatZ + right.z(),
                pThroatX, pThroatY, pThroatZ, right, time * 27.0F, warmTint);
        drawArm(poseStack, buffers, packedLight, false,
                -shoulderX, shoulderY, shoulderZ,
                (throatX + left.x() - tremorX) * projRatio,
                (throatY + left.y() - tremorY) * projRatio,
                throatZ + left.z(),
                pThroatX, pThroatY, pThroatZ, left, time * 23.0F + 1.9F, warmTint);
    }

    private void drawArm(PoseStack poseStack, MultiBufferSource buffers, int packedLight,
                         boolean rightArm, float shoulderX, float shoulderY, float shoulderZ,
                         float handX, float handY, float handZ,
                         float throatX, float throatY, float throatZ,
                         PastRabbitStrangleTimeline.ArmPose armPose, float phase,
                         float warmTint) {
        float alpha = Mth.clamp(armPose.alpha(), 0.0F, 1.0F);
        if (alpha <= 0.01F) return;

        Vector3f shoulder = new Vector3f(shoulderX, shoulderY, shoulderZ);
        Vector3f hand = new Vector3f(handX, handY, handZ);
        Vector3f armVec = new Vector3f(hand).sub(shoulder);
        float rawDist = armVec.length();
        if (rawDist < 1.0E-4F) return;
        Vector3f armDir = new Vector3f(armVec).div(rawDist);

        // Unstretched 1:1 arm length: solve exact elbow angle via Law of Cosines!
        // If the shoulder happens to be slightly farther than natural reach (e.g. during initial lean-in),
        // gently slide the shoulder forward along armDir rather than stretching the arm geometry.
        if (rawDist > MAX_REACH) {
            shoulder.fma(rawDist - MAX_REACH, armDir);
            rawDist = MAX_REACH;
        }
        float d = Mth.clamp(rawDist, MIN_REACH, MAX_REACH);

        // Law of Cosines for elbow exterior bend (0 = fully straight, pi = folded back):
        // d^2 = L1^2 + L2^2 + 2 * L1 * L2 * cos(bend)
        float cosBend = Mth.clamp(
                (d * d - UPPER_LEN * UPPER_LEN - FORE_LEN * FORE_LEN) / (2.0F * UPPER_LEN * FORE_LEN),
                -0.85F, 0.97F);
        float elbowBendRad = (float) Math.acos(cosBend);
        float effY = UPPER_LEN + FORE_LEN * Mth.cos(elbowBendRad);
        float effZ = FORE_LEN * Mth.sin(elbowBendRad);
        float shoulderOffsetRad = (float) Math.atan2(effZ, effY);

        // Local -Z is the palm / bend-inside side. Aim it inward toward her throat center and slightly
        // upward so the elbow naturally bows outward toward the lower screen corner.
        float sideSign = rightArm ? 1.0F : -1.0F;
        Vector3f toThroat = new Vector3f(throatX - handX, throatY - handY, throatZ - handZ);
        Vector3f palmDir = new Vector3f(
                toThroat.x * 1.15F - sideSign * 0.44F,
                toThroat.y * 0.65F + 0.22F,
                toThroat.z * 0.45F - 0.26F
        );
        if (palmDir.lengthSquared() < 1.0E-5F) {
            palmDir.set(-sideSign * 0.7F, 0.3F, -0.6F);
        }
        palmDir.normalize();

        // Build orthonormal basis: local +Y points back from hand to shoulder, local +Z points away from palm (elbow-out).
        Vector3f yAxis = new Vector3f(armDir).negate();
        Vector3f zAxis = new Vector3f(palmDir).negate();
        float zd = zAxis.dot(yAxis);
        zAxis.fma(-zd, yAxis);
        if (zAxis.lengthSquared() < 1.0E-5F) {
            zAxis.set(sideSign, -0.4F, 0.2F);
            zAxis.fma(-zAxis.dot(yAxis), yAxis);
        }
        zAxis.normalize();
        Vector3f xAxis = new Vector3f(yAxis).cross(zAxis).normalize();
        zAxis.set(xAxis).cross(yAxis).normalize();

        float twistRad = (armPose.twistDeg() + Mth.sin(phase) * 0.50F) * Mth.DEG_TO_RAD;
        if (Math.abs(twistRad) > 1.0E-4F) {
            Quaternionf twist = new Quaternionf().fromAxisAngleRad(yAxis, twistRad);
            twist.transform(xAxis);
            twist.transform(zAxis);
        }

        // Compensate shoulder pitch around local +X so the elbow bows outward while the palm lands
        // at the exact 1:1 unstretched target coordinate `hand`.
        Quaternionf elbowComp = new Quaternionf().fromAxisAngleRad(xAxis, -shoulderOffsetRad);
        elbowComp.transform(yAxis);
        elbowComp.transform(zAxis);

        Matrix3f basis = new Matrix3f();
        basis.setColumn(0, xAxis);
        basis.setColumn(1, yAxis);
        basis.setColumn(2, zAxis);
        Quaternionf rotation = basis.getNormalizedRotation(new Quaternionf());

        float rTint = 1.0F + warmTint * 0.06F;
        float gTint = 1.0F - warmTint * 0.07F;
        float bTint = 1.0F - warmTint * 0.05F;

        poseStack.pushPose();
        try {
            poseStack.translate(shoulder.x, shoulder.y, shoulder.z);
            poseStack.mulPose(rotation);
            // Strictly unstretched length (Y = 1.0F); delicate sleeve width so the lace cuffs frame her neck cleanly
            poseStack.scale(0.82F, 1.0F, 0.82F);
            RenderSystem.setShaderColor(rTint, gTint, bTint, alpha);
            animatable.showRightArm = rightArm;
            animatable.elbowBendRad = elbowBendRad;
            animatable.forearmRollRad = sideSign * 0.14F;
            RenderType renderType = RenderType.entityTranslucent(ARM_TEXTURE);
            VertexConsumer buffer = buffers.getBuffer(renderType);
            renderer.render(poseStack, animatable, buffers, renderType, buffer, packedLight);
        } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            poseStack.popPose();
        }
    }

    static final class ArmAnimatable implements GeoAnimatable {
        private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
        boolean showRightArm = true;
        float elbowBendRad = 0.0F;
        float forearmRollRad = 0.0F;

        @Override
        public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}

        @Override
        public AnimatableInstanceCache getAnimatableInstanceCache() {
            return cache;
        }

        @Override
        public double getTick(Object object) {
            return 0.0D;
        }
    }

    private static final class ArmRenderer extends GeoObjectRenderer<ArmAnimatable> {
        ArmRenderer() {
            super(new GeoModel<>() {
                @Override public ResourceLocation getModelResource(ArmAnimatable a) { return ARM_MODEL; }
                @Override public ResourceLocation getTextureResource(ArmAnimatable a) { return ARM_TEXTURE; }
                @Override public ResourceLocation getAnimationResource(ArmAnimatable a) { return ARM_ANIMATION; }

                @Override
                public void setCustomAnimations(ArmAnimatable animatable, long id, AnimationState<ArmAnimatable> state) {
                    super.setCustomAnimations(animatable, id, state);
                    boolean showGeoRight = !animatable.showRightArm;
                    getBone("RightArm").ifPresent(b -> {
                        b.setHidden(!showGeoRight);
                        b.setChildrenHidden(!showGeoRight);
                    });
                    getBone("LeftArm").ifPresent(b -> {
                        b.setHidden(showGeoRight);
                        b.setChildrenHidden(showGeoRight);
                    });
                    getBone("RightForearm").ifPresent(b -> {
                        b.setRotX(animatable.elbowBendRad);
                        b.setRotY(animatable.forearmRollRad);
                        b.setRotZ(0.0F);
                    });
                    getBone("LeftForearm").ifPresent(b -> {
                        b.setRotX(animatable.elbowBendRad);
                        b.setRotY(animatable.forearmRollRad);
                        b.setRotZ(0.0F);
                    });
                }
            });
        }

        @Override
        public void preRender(PoseStack poseStack, ArmAnimatable animatable, BakedGeoModel model,
                              MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                              float partialTick, int packedLight, int packedOverlay,
                              float red, float green, float blue, float alpha) {
            this.objectRenderTranslations = new org.joml.Matrix4f(poseStack.last().pose());
            scaleModelForRender(this.scaleWidth, this.scaleHeight, poseStack, animatable, model, isReRender,
                    partialTick, packedLight, packedOverlay);
        }
    }
}
