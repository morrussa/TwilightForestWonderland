package dev.twilightwonderland.client.hatter;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.firstperson.BondSceneRig;
import dev.twilightwonderland.hatter.MadHatterEntities;
import dev.twilightwonderland.hatter.MadHatterEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * GeckoLib 4 renderer for Mad Hatter ("疯帽酱"), matching Time Rabbit & Sea Bunny's
 * exact 0.76F anime rig scale with smooth procedural head tracking.
 */
public final class MadHatterRenderer extends GeoEntityRenderer<MadHatterEntity> {
    private static final ResourceLocation MODEL =
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "geo/mad_hatter.geo.json");
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "textures/entity/mad_hatter.png");
    private static final ResourceLocation ANIMATION =
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "animations/mad_hatter.animation.json");

    public MadHatterRenderer(EntityRendererProvider.Context context) {
        super(context, new GeoModel<>() {
            @Override
            public ResourceLocation getModelResource(MadHatterEntity entity) {
                return MODEL;
            }

            @Override
            public ResourceLocation getTextureResource(MadHatterEntity entity) {
                return TEXTURE;
            }

            @Override
            public ResourceLocation getAnimationResource(MadHatterEntity entity) {
                return ANIMATION;
            }

            @Override
            public void setCustomAnimations(MadHatterEntity entity, long instanceId,
                                            AnimationState<MadHatterEntity> state) {
                float pt = state.getPartialTick();
                float bodyYaw = Mth.rotLerp(pt, entity.yBodyRotO, entity.yBodyRot);
                float headYaw = Mth.rotLerp(pt, entity.yHeadRotO, entity.yHeadRot);
                float netYaw = Mth.clamp(Mth.wrapDegrees(headYaw - bodyYaw), -52.0F, 52.0F);
                float headPitch = Mth.clamp(Mth.lerp(pt, entity.xRotO, entity.getXRot()), -26.0F, 26.0F);
                // The clips animate AllHead. Use its unkeyed child for absolute tracking: never
                // add the previous frame's offset to a shared baked bone.
                getBone("Head").ifPresent(head -> {
                    head.setRotY(entity.inBondScene() ? 0 : -netYaw * Mth.DEG_TO_RAD);
                    head.setRotX(entity.inBondScene() ? 0 : -headPitch * Mth.DEG_TO_RAD);
                });
                var scene = MadHatterTeaCinematicClient.INSTANCE;
                if (scene.owns(entity)) {
                    // At low SEN the eye under the short fringe keeps watching you through the sip.
                    // These channels all have a fresh absolute key in the clip, including its last frame.
                    float watch = scene.pose(pt).chill();
                    if (watch > 0) {
                        getBone("EyeRight").ifPresent(eye -> eye.setScaleY(Mth.lerp(watch, eye.getScaleY(), 1.06F)));
                        getBone("EyelidRight").ifPresent(lid -> {
                            lid.setPosY(Mth.lerp(watch, lid.getPosY(), 0.045F));
                            lid.setScaleY(Mth.lerp(watch, lid.getScaleY(), 1.03F));
                        });
                        getBone("IrisRight").ifPresent(iris -> {
                            iris.setPosX(Mth.lerp(watch, iris.getPosX(), -0.1F));
                            iris.setPosY(Mth.lerp(watch, iris.getPosY(), 0.055F));
                        });
                    }
                }
            }
        });
        this.shadowRadius = 0.30F;
    }

    @Override
    protected void applyRotations(MadHatterEntity entity, PoseStack pose, float age, float yaw, float pt) {
        super.applyRotations(entity, pose, age, entity.inBondScene() ? entity.sceneYaw() : yaw, pt);
    }

    @Override
    public void render(MadHatterEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        poseStack.pushPose();
        try {
            poseStack.scale(BondSceneRig.SCALE, BondSceneRig.SCALE, BondSceneRig.SCALE);
            super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
        } finally {
            poseStack.popPose();
        }
        if (!entity.inBondScene() || !entity.isAlive() || entity.isInvisible()) return;
        var scene = MadHatterTeaCinematicClient.INSTANCE;
        boolean local = scene.owns(entity);
        var motion = local ? scene.pose(partialTick)
                : MadHatterTeaTimeline.sample((entity.clientTeaTicks() + partialTick) / 20F, false);
        if (motion.hand() <= 0 && motion.transfer() <= 0) return;
        var locator = getGeoModel().getBone("RightHandLocator").orElse(null);
        var head = getGeoModel().getBone("Head").orElse(null);
        if (locator == null || head == null) return;
        Vec3 palm = BondSceneRig.point(locator, -0.34F, -0.17F);
        Vec3 mouth = BondSceneRig.point(head, 0.22F, -4.08F);
        Vec3 base = motion.cup(palm, mouth);
        poseStack.pushPose();
        try {
            poseStack.mulPose(Axis.YP.rotationDegrees(-entity.sceneYaw()));
            MadHatterTeaCup.render(poseStack, bufferSource, packedLight, base, motion);
            if (local && motion.hand() > 0) {
                BondSceneRig.wrist(poseStack, bufferSource, packedLight, motion.playerWrist(base),
                        -0.6F * motion.hand());
            }
        } finally {
            poseStack.popPose();
        }
    }

    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent
        public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(MadHatterEntities.MAD_HATTER.get(), MadHatterRenderer::new);
        }
    }
}
