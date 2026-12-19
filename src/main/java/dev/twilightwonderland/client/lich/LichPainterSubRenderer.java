package dev.twilightwonderland.client.lich;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.core.object.Color;
import software.bernie.geckolib.renderer.GeoObjectRenderer;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Renders the Lich's human Painter proxy cleanly via GeckoLib {@link GeoObjectRenderer} with
 * arbitrary translucency, clip selection, and orientation matching the underlying entity or toppled easel.
 */
public final class LichPainterSubRenderer extends GeoObjectRenderer<LichPainterAnimatable> {
    private static final Map<Object, LichPainterAnimatable> PROXIES = new WeakHashMap<>();

    public LichPainterSubRenderer() {
        super(new LichPainterModel());
    }

    public static LichPainterAnimatable proxyFor(Object owner) {
        return PROXIES.computeIfAbsent(owner, k -> new LichPainterAnimatable());
    }

    public static void clearCache() {
        PROXIES.clear();
    }

    @Override
    public RenderType getRenderType(LichPainterAnimatable animatable, ResourceLocation texture,
                                    MultiBufferSource bufferSource, float partialTick) {
        return animatable.renderAlpha() < 0.99F
                ? RenderType.entityTranslucent(texture)
                : RenderType.entityCutoutNoCull(texture);
    }

    @Override
    public Color getRenderColor(LichPainterAnimatable animatable, float partialTick, int packedLight) {
        float a = Mth.clamp(animatable.renderAlpha(), 0.0F, 1.0F);
        return Color.ofRGBA(1.0F, 1.0F, 1.0F, a);
    }

    public void renderPainter(
            Object owner,
            String clip,
            boolean hideBrush,
            float alpha,
            float bodyYawDeg,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int packedLight
    ) {
        if (alpha <= 0.01F) {
            return;
        }
        LichPainterAnimatable proxy = proxyFor(owner);
        proxy.configure(clip, hideBrush, alpha);

        poseStack.pushPose();
        // Match Minecraft LivingEntityRenderer facing convention (GeoObjectRenderer does not auto-rotate entity yaw).
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYawDeg));
        // GeoObjectRenderer translates (+0.5, +0.51, +0.5) internally; undo that block-center shift for entity feet origin!
        poseStack.translate(-0.5, -0.51, -0.5);
        this.render(poseStack, proxy, buffers, null, null, packedLight);
        poseStack.popPose();
    }
}
