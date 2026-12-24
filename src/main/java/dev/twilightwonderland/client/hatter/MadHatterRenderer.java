package dev.twilightwonderland.client.hatter;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.hatter.MadHatterEntities;
import dev.twilightwonderland.hatter.MadHatterEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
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
    private static final float RIG_SCALE = 0.76F;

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
                if (entity.animState() == MadHatterEntity.ANIM_EMBRACE_TEA) return;
                float pt = state.getPartialTick();
                float bodyYaw = Mth.rotLerp(pt, entity.yBodyRotO, entity.yBodyRot);
                float headYaw = Mth.rotLerp(pt, entity.yHeadRotO, entity.yHeadRot);
                float netYaw = Mth.clamp(Mth.wrapDegrees(headYaw - bodyYaw), -52.0F, 52.0F);
                float headPitch = Mth.clamp(Mth.lerp(pt, entity.xRotO, entity.getXRot()), -26.0F, 26.0F);
                getBone("AllHead").ifPresent(head -> {
                    head.setRotY(head.getRotY() - netYaw * Mth.DEG_TO_RAD);
                    head.setRotX(head.getRotX() - headPitch * Mth.DEG_TO_RAD);
                });
            }
        });
        this.shadowRadius = 0.30F;
    }

    @Override
    public void render(MadHatterEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        poseStack.pushPose();
        poseStack.scale(RIG_SCALE, RIG_SCALE, RIG_SCALE);
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
        poseStack.popPose();
    }

    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent
        public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(MadHatterEntities.MAD_HATTER.get(), MadHatterRenderer::new);
        }
    }
}
