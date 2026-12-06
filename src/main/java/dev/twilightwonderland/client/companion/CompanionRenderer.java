package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.WonderlandCompanion;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class CompanionRenderer extends GeoEntityRenderer<WonderlandCompanion> {
    private static final ResourceLocation MODEL =
            new ResourceLocation(TwilightWonderland.MOD_ID, "geo/rabbit_messenger_maiden.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/rabbit_messenger_maiden.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(TwilightWonderland.MOD_ID, "animations/rabbit_messenger_maiden.animation.json");

    public CompanionRenderer(EntityRendererProvider.Context context) {
        super(context, new GeoModel<>() {
            @Override public ResourceLocation getModelResource(WonderlandCompanion entity) { return MODEL; }
            @Override public ResourceLocation getTextureResource(WonderlandCompanion entity) { return TEXTURE; }
            @Override public ResourceLocation getAnimationResource(WonderlandCompanion entity) { return ANIMATION; }

            @Override
            public void setCustomAnimations(WonderlandCompanion entity, long id, AnimationState<WonderlandCompanion> state) {
                if (entity.talkTicks() > 0 || entity.attackAnimTicks() > 0) return;
                var look = state.getData(DataTickets.ENTITY_MODEL_DATA);
                if (look != null) {
                    getBone("Head").ifPresent(head -> {
                        head.setRotX(look.headPitch() * Mth.DEG_TO_RAD);
                        head.setRotY(look.netHeadYaw() * Mth.DEG_TO_RAD);
                    });
                }
            }
        });
        shadowRadius = 0.34F;
    }

    @Override
    public void render(WonderlandCompanion entity, float yaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        shadowRadius = entity.seated() ? 0.30F : 0.34F;
        pose.pushPose();
        pose.scale(0.76F, 0.76F, 0.76F);
        super.render(entity, yaw, partialTick, pose, buffers, light);
        pose.popPose();
    }
}
