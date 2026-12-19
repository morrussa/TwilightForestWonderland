package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.WonderlandCompanion;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.BlockAndItemGeoLayer;

import javax.annotation.Nullable;

public final class CompanionRenderer extends GeoEntityRenderer<WonderlandCompanion> {
    private static final ResourceLocation MODEL =
            new ResourceLocation(TwilightWonderland.MOD_ID, "geo/rabbit_messenger_maiden.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/rabbit_messenger_maiden.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(TwilightWonderland.MOD_ID, "animations/rabbit_messenger_maiden.animation.json");

    private static final String RIGHT_HAND_BONE = "RightHandLocator";
    private static final String LEFT_HAND_BONE = "LeftHandLocator";

    public CompanionRenderer(EntityRendererProvider.Context context) {
        super(context, new GeoModel<>() {
            @Override public ResourceLocation getModelResource(WonderlandCompanion entity) { return MODEL; }
            @Override public ResourceLocation getTextureResource(WonderlandCompanion entity) { return TEXTURE; }
            @Override public ResourceLocation getAnimationResource(WonderlandCompanion entity) { return ANIMATION; }

            @Override
            public void setCustomAnimations(WonderlandCompanion entity, long id, AnimationState<WonderlandCompanion> state) {
                if (entity.talkTicks() > 0 || entity.attackAnimTicks() > 0
                        || entity.peekShyTicks() > 0 || entity.patTicks() > 0
                        || entity.happyTicks() > 0 || entity.sleepyDoze()
                        || entity.hugTicks() > 0) {
                    return;
                }
                var look = state.getData(DataTickets.ENTITY_MODEL_DATA);
                if (look != null) {
                    getBone("Head").ifPresent(head -> {
                        head.setRotX(look.headPitch() * Mth.DEG_TO_RAD);
                        head.setRotY(look.netHeadYaw() * Mth.DEG_TO_RAD);
                    });
                }
            }
        });
        addRenderLayer(new BlockAndItemGeoLayer<>(this) {
            @Nullable
            @Override
            protected ItemStack getStackForBone(GeoBone bone, WonderlandCompanion animatable) {
                return switch (bone.getName()) {
                    case RIGHT_HAND_BONE -> animatable.getMainHandItem();
                    case LEFT_HAND_BONE -> animatable.getOffhandItem();
                    default -> null;
                };
            }

            @Override
            protected ItemDisplayContext getTransformTypeForStack(GeoBone bone, ItemStack stack, WonderlandCompanion animatable) {
                return switch (bone.getName()) {
                    case RIGHT_HAND_BONE -> ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
                    case LEFT_HAND_BONE -> ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
                    default -> ItemDisplayContext.NONE;
                };
            }

            @Override
            protected void renderStackForBone(PoseStack poseStack, GeoBone bone, ItemStack stack,
                                              WonderlandCompanion animatable, MultiBufferSource bufferSource,
                                              float partialTick, int packedLight, int packedOverlay) {
                if (stack.isEmpty()) return;
                poseStack.pushPose();
                if (RIGHT_HAND_BONE.equals(bone.getName())) {
                    poseStack.mulPose(Axis.XP.rotationDegrees(-90.0F));
                    poseStack.translate(0.0, 0.08, -0.04);
                } else if (LEFT_HAND_BONE.equals(bone.getName())) {
                    poseStack.mulPose(Axis.XP.rotationDegrees(stack.getItem() instanceof ShieldItem ? -20.0F : -90.0F));
                    poseStack.translate(0.0, 0.08, -0.04);
                }
                super.renderStackForBone(poseStack, bone, stack, animatable, bufferSource, partialTick, packedLight, packedOverlay);
                poseStack.popPose();
            }
        });
        shadowRadius = 0.34F;
    }

    @Override
    public void render(WonderlandCompanion entity, float yaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        if (RabbitHugCinematicClient.shouldHideCompanion(entity)
                || dev.twilightwonderland.client.item.DealerScene.atTable()) {
            return;
        }
        shadowRadius = entity.seated() ? 0.30F : 0.34F;
        pose.pushPose();
        pose.scale(0.76F, 0.76F, 0.76F);
        super.render(entity, yaw, partialTick, pose, buffers, light);
        pose.popPose();
    }
}
