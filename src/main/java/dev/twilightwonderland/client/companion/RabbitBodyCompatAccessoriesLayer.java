package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.config.WonderlandClientConfig;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

/**
 * Adds lightweight rabbit ears, tiny gothic crown, hair watch bow, bustle bow, and fluffy tail
 * onto the vanilla PlayerModel while the player is inhabiting the White Rabbit's body in COMPAT_ALEX mode.
 */
public final class RabbitBodyCompatAccessoriesLayer
        extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private final RabbitBodyAccessoriesModel accessories;

    public RabbitBodyCompatAccessoriesLayer(
            RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
            EntityModelSet modelSet) {
        super(parent);
        this.accessories = new RabbitBodyAccessoriesModel(
                modelSet.bakeLayer(RabbitBodyAccessoriesModel.LAYER_LOCATION));
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                       AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (player.isInvisible() || !ClientRabbitBodyState.isEmbodied(player)) return;
        if (WonderlandClientConfig.rabbitBodyRenderMode() != WonderlandClientConfig.RabbitBodyRenderMode.COMPAT_ALEX) {
            return;
        }
        if (!WonderlandClientConfig.rabbitBodyCompatAccessoriesEnabled()) return;

        accessories.setupAnim(player, limbSwing, limbSwingAmount, ageInTicks, partialTick);
        VertexConsumer consumer = bufferSource.getBuffer(
                RenderType.entityCutoutNoCull(ClientRabbitBodyState.ACCESSORIES_TEXTURE));
        int overlay = LivingEntityRenderer.getOverlayCoords(player, 0.0F);

        poseStack.pushPose();
        getParentModel().head.translateAndRotate(poseStack);
        accessories.renderHeadParts(poseStack, consumer, packedLight, overlay);
        poseStack.popPose();

        poseStack.pushPose();
        getParentModel().body.translateAndRotate(poseStack);
        accessories.renderBodyParts(poseStack, consumer, packedLight, overlay);
        poseStack.popPose();
    }
}
