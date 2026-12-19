package dev.twilightwonderland.client.messenger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.messenger.MessengerLifecycle;
import dev.twilightwonderland.messenger.RabbitMessenger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animation.AnimationState;

public final class MessengerRenderer extends GeoEntityRenderer<RabbitMessenger> {
    public MessengerRenderer(EntityRendererProvider.Context context) {
        super(context, new GeoModel<>() {
            private ResourceLocation path(RabbitMessenger entity, String prefix, String suffix) {
                return new ResourceLocation(TwilightWonderland.MOD_ID, prefix + "rabbit_messenger_"
                        + (entity.maiden() ? "maiden" : "beast") + suffix);
            }
            @Override public ResourceLocation getModelResource(RabbitMessenger entity) { return path(entity, "geo/", ".geo.json"); }
            @Override public ResourceLocation getTextureResource(RabbitMessenger entity) { return path(entity, "textures/entity/", ".png"); }
            @Override public ResourceLocation getAnimationResource(RabbitMessenger entity) { return path(entity, "animations/", ".animation.json"); }
            @Override public void setCustomAnimations(RabbitMessenger entity, long id, AnimationState<RabbitMessenger> state) {
                if (entity.talking() || entity.leaving() || entity.attackTicks() > 0) return;
                var look = state.getData(DataTickets.ENTITY_MODEL_DATA);
                if (look != null) getBone("Head").or(() -> getBone("head")).ifPresent(head -> {
                    head.setRotX(look.headPitch() * net.minecraft.util.Mth.DEG_TO_RAD);
                    head.setRotY(look.netHeadYaw() * net.minecraft.util.Mth.DEG_TO_RAD);
                });
            }
        });
        shadowRadius = .3F;
    }

    @Override public boolean shouldRender(RabbitMessenger entity, Frustum frustum, double x, double y, double z) {
        var viewer = Minecraft.getInstance().player;
        return viewer != null && !dev.twilightwonderland.client.item.DealerScene.atTable()
                && entity.belongsTo(viewer) && super.shouldRender(entity, frustum, x, y, z);
    }

    @Override public void render(RabbitMessenger entity, float yaw, float partialTick, PoseStack pose,
                                 MultiBufferSource buffers, int light) {
        var viewer = Minecraft.getInstance().player;
        if (viewer == null || !entity.belongsTo(viewer)) return;
        float fade = entity.leaving() ? Math.min(1, (entity.fadeTicks() + partialTick) / MessengerLifecycle.FADE_TICKS) : 0;
        shadowRadius = (entity.maiden() ? .35F : .22F) * (1 - fade);
        pose.pushPose();
        if (entity.maiden()) pose.scale(.76F, .76F, .76F);
        if (fade > 0) {
            pose.translate(0, fade * .7, 0);
            float scale = Math.max(.01F, 1 - fade * fade);
            pose.scale(scale, scale, scale);
        }
        if (fade < .9F) super.render(entity, yaw, partialTick, pose, buffers, light);
        pose.popPose();
        if (entity.givingKeepsake() && fade > .55F) {
            pose.pushPose();
            pose.translate(0, .7, 0);
            pose.mulPose(Axis.YP.rotationDegrees((entity.tickCount + partialTick) * 5));
            float size = Math.min(.6F, (fade - .55F) * 2);
            pose.scale(size, size, size);
            Minecraft.getInstance().getItemRenderer().renderStatic(new ItemStack(WonderlandItems.RABBIT_CHARM.get()),
                    ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY, pose, buffers, entity.level(), entity.getId());
            pose.popPose();
        }
    }
}
