package dev.twilightwonderland.client.boat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.boat.PaperBoatColors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * Renders the watertight origami {@link PaperBoatModel} in first-person hand, third-person hand,
 * ground drops, and item frames so held paper boats match the placed entity identically
 * (while inventory GUI continues to render the crisp 16x16 pixel-art icon).
 */
public final class PaperBoatItemRenderer extends BlockEntityWithoutLevelRenderer {
    private static PaperBoatItemRenderer instance;
    private final PaperBoatModel model = new PaperBoatModel();

    private PaperBoatItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    public static PaperBoatItemRenderer instance() {
        if (instance == null) {
            instance = new PaperBoatItemRenderer();
        }
        return instance;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext displayContext, PoseStack poseStack,
                             MultiBufferSource buffers, int packedLight, int packedOverlay) {
        poseStack.pushPose();
        // Center the 2.25-block-long origami hull neatly inside the [0..1] item cube.
        poseStack.translate(0.5F, 0.24F, 0.5F);
        poseStack.scale(0.46F, 0.46F, 0.46F);

        float[] rgb = PaperBoatColors.tintRgb(PaperBoatColors.getColor(stack));
        VertexConsumer consumer = buffers.getBuffer(RenderType.entitySolid(PaperBoatModel.TEXTURE));
        model.renderOrigami(poseStack, consumer, packedLight, packedOverlay,
                rgb[0], rgb[1], rgb[2], 1.0F, 0.0F, 0.0F);
        poseStack.popPose();
    }
}
