package dev.twilightwonderland.client.decor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.decor.SwingSeatEntity;
import dev.twilightwonderland.decor.WonderlandSwingBlock;
import dev.twilightwonderland.decor.WonderlandSwingBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Pure 16px-texel Minecraft voxel renderer for {@link WonderlandSwingBlockEntity}.
 *
 * <p>Uses vanilla {@code minecraft:textures/block/chain.png} tiled 1:1 vertically every block
 * for the iron suspension chains, and our 16x16 weathered dark-wood & wrought-iron plank
 * texture for the wooden swing seat and iron brackets.
 */
public final class WonderlandSwingRenderer implements BlockEntityRenderer<WonderlandSwingBlockEntity> {
    private static final ResourceLocation VANILLA_CHAIN = new ResourceLocation("minecraft", "textures/block/chain.png");
    private static final ResourceLocation SWING_TEXTURE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/block/wonderland_swing.png");

    private static final float CHAIN_X = 6.0F / 16.0F;      // 2px inset from left/right block edges
    private static final float CHAIN_HALF_W = 1.5F / 16.0F; // exact 3px vanilla chain quad width
    private static final float SEAT_HALF_W = 7.0F / 16.0F;  // 14px wide seat plank
    private static final float SEAT_HALF_H = 1.0F / 16.0F;  // 2px thick seat plank
    private static final float SEAT_HALF_D = 3.5F / 16.0F;  // 7px deep seat plank
    private static final float CLASP_HALF_W = 1.0F / 16.0F; // 2px iron clasp width
    private static final float CLASP_HALF_H = 1.5F / 16.0F; // 3px iron clasp height
    private static final float CLASP_HALF_D = 4.0F / 16.0F; // 8px iron clasp depth

    public WonderlandSwingRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(WonderlandSwingBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight, int packedOverlay) {
        Level level = be.getLevel();
        BlockState state = be.getBlockState();
        BlockPos pos = be.getBlockPos();
        Direction facing = state.getValue(WonderlandSwingBlock.FACING);
        boolean broken = state.getValue(WonderlandSwingBlock.BROKEN);
        int beamHeight = be.beamHeight();
        float ropeLen = Math.max(0.75F, beamHeight - SwingSeatEntity.SEAT_REST_Y);

        float time = level != null ? (level.getGameTime() + partialTick) : 0.0F;
        float phase = (pos.getX() * 0.37F) + (pos.getZ() * 0.61F);

        poseStack.pushPose();
        poseStack.translate(0.5F, 0.0F, 0.5F);
        poseStack.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));

        if (broken) {
            renderBrokenSwing(poseStack, buffers, packedLight, packedOverlay, beamHeight, ropeLen, time, phase);
        } else {
            float swingAngle = resolveIntactSwingAngle(level, pos, partialTick, time, phase);
            renderIntactSwing(poseStack, buffers, packedLight, packedOverlay, beamHeight, ropeLen, swingAngle);
        }

        poseStack.popPose();
    }

    private float resolveIntactSwingAngle(Level level, BlockPos pos, float partialTick, float time, float phase) {
        if (level != null) {
            List<SwingSeatEntity> seats = level.getEntitiesOfClass(SwingSeatEntity.class,
                    WonderlandSwingBlock.seatSearchBox(pos),
                    seat -> seat.anchorPos().equals(pos) && seat.isAlive());
            if (!seats.isEmpty()) {
                return seats.get(0).interpolatedAngle(partialTick);
            }
        }
        // Subtle twilight breeze sway when empty
        return Mth.sin(time * 0.045F + phase) * 0.024F;
    }

    private static void renderIntactSwing(PoseStack poseStack, MultiBufferSource buffers,
                                          int light, int overlay, int beamHeight, float ropeLen, float swingAngle) {
        poseStack.pushPose();
        poseStack.translate(0.0F, beamHeight, 0.0F);
        poseStack.mulPose(Axis.XP.rotation(-swingAngle));

        // 1. Two crisp vanilla-textured iron chains from beam underside (y=0) down to the iron clasps (y=-ropeLen)
        VertexConsumer chainVc = buffers.getBuffer(RenderType.entityCutoutNoCull(VANILLA_CHAIN));
        drawChainColumn(poseStack, chainVc, -CHAIN_X, 0.0F, -ropeLen + CLASP_HALF_H, light, overlay);
        drawChainColumn(poseStack, chainVc, CHAIN_X, 0.0F, -ropeLen + CLASP_HALF_H, light, overlay);

        // 2. Wooden plank seat + left & right wrought-iron clasp brackets
        VertexConsumer woodVc = buffers.getBuffer(RenderType.entityCutoutNoCull(SWING_TEXTURE));
        poseStack.translate(0.0F, -ropeLen, 0.0F);
        drawSeatPlankAndClasps(poseStack, woodVc, light, overlay);

        poseStack.popPose();
    }

    private static void renderBrokenSwing(PoseStack poseStack, MultiBufferSource buffers,
                                          int light, int overlay, int beamHeight, float ropeLen,
                                          float time, float phase) {
        float breezeLeft = Mth.sin(time * 0.038F + phase) * 0.022F;
        float breezeStub = Mth.sin(time * 0.055F + phase + 1.4F) * 0.032F;
        float tiltDeg = -22.5F + Mth.sin(time * 0.03F + phase) * 1.1F;

        // 1. Snapped right chain stub dangling ~0.85 blocks beneath the crossbeam
        VertexConsumer chainVc = buffers.getBuffer(RenderType.entityCutoutNoCull(VANILLA_CHAIN));
        poseStack.pushPose();
        poseStack.translate(CHAIN_X, beamHeight, 0.0F);
        poseStack.mulPose(Axis.XP.rotation(breezeStub));
        poseStack.mulPose(Axis.ZP.rotation(breezeStub * 0.6F));
        drawChainColumn(poseStack, chainVc, 0.0F, 0.0F, -Math.min(0.85F, ropeLen * 0.45F), light, overlay);
        poseStack.popPose();

        // 2. Intact left chain holding the tilted wooden seat plank
        poseStack.pushPose();
        poseStack.translate(-CHAIN_X, beamHeight, 0.0F);
        poseStack.mulPose(Axis.XP.rotation(breezeLeft));
        float leftDrop = Math.max(0.65F, ropeLen - 0.06F);
        drawChainColumn(poseStack, chainVc, 0.0F, 0.0F, -leftDrop + CLASP_HALF_H, light, overlay);

        // Pivot the plank around its intact left iron clasp at exact Minecraft 22.5° crook
        poseStack.translate(0.0F, -leftDrop, 0.0F);
        poseStack.mulPose(Axis.ZP.rotationDegrees(tiltDeg));
        poseStack.translate(CHAIN_X, 0.0F, 0.0F);

        // Short broken chain tail hanging off the dropped right iron clasp
        poseStack.pushPose();
        poseStack.translate(CHAIN_X, CLASP_HALF_H, 0.0F);
        poseStack.mulPose(Axis.ZP.rotationDegrees(-tiltDeg)); // hang vertically downward under gravity
        drawChainColumn(poseStack, chainVc, 0.0F, 0.0F, -0.32F, light, overlay);
        poseStack.popPose();

        // Wooden seat plank + wrought-iron clasps
        VertexConsumer woodVc = buffers.getBuffer(RenderType.entityCutoutNoCull(SWING_TEXTURE));
        drawSeatPlankAndClasps(poseStack, woodVc, light, overlay);
        poseStack.popPose();
    }

    /**
     * Draws a vertical chain column matching vanilla {@code assets/minecraft/models/block/chain.json}
     * pixel-for-pixel (two orthogonal 3px crossed planes rotated 45° around Y, tiled 1:1 every 1.0 block).
     */
    private static void drawChainColumn(PoseStack poseStack, VertexConsumer vc, float x,
                                        float topY, float bottomY, int light, int overlay) {
        float total = topY - bottomY;
        if (total <= 0.01F) return;

        poseStack.pushPose();
        poseStack.translate(x, 0.0F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(45.0F));
        Matrix4f mat = poseStack.last().pose();
        Matrix3f norm = poseStack.last().normal();

        float cursorY = topY;
        while (cursorY > bottomY + 0.001F) {
            float segTop = cursorY;
            float segBot = Math.max(bottomY, cursorY - 1.0F);
            float vEnd = segTop - segBot; // 1:1 vertical texel ratio (0..1 per block)

            // Plane A (Z = 0, width 3px): vanilla U = [0/16 .. 3/16]
            quadDoubleSided(mat, norm, vc,
                    -CHAIN_HALF_W, segTop, 0.0F,
                    CHAIN_HALF_W, segTop, 0.0F,
                    CHAIN_HALF_W, segBot, 0.0F,
                    -CHAIN_HALF_W, segBot, 0.0F,
                    0.0F, 0.0F, 3.0F / 16.0F, vEnd,
                    0.0F, 0.0F, 1.0F, light, overlay);

            // Plane B (X = 0, depth 3px): vanilla U = [3/16 .. 6/16]
            quadDoubleSided(mat, norm, vc,
                    0.0F, segTop, -CHAIN_HALF_W,
                    0.0F, segTop, CHAIN_HALF_W,
                    0.0F, segBot, CHAIN_HALF_W,
                    0.0F, segBot, -CHAIN_HALF_W,
                    3.0F / 16.0F, 0.0F, 6.0F / 16.0F, vEnd,
                    1.0F, 0.0F, 0.0F, light, overlay);

            cursorY = segBot;
        }
        poseStack.popPose();
    }

    private static void drawSeatPlankAndClasps(PoseStack poseStack, VertexConsumer vc, int light, int overlay) {
        // Main 14x2x7 weathered dark-wood plank: top/bottom use y=0..7 wood grain, edges use y=12..15 edge grain
        drawBox(poseStack, vc,
                -SEAT_HALF_W, -SEAT_HALF_H, -SEAT_HALF_D,
                SEAT_HALF_W, SEAT_HALF_H, SEAT_HALF_D,
                1.0F / 16.0F, 0.0F, 15.0F / 16.0F, 7.0F / 16.0F,
                1.0F / 16.0F, 12.0F / 16.0F, 15.0F / 16.0F, 14.0F / 16.0F,
                light, overlay);

        // Left & right 2x3x8 wrought-iron clasps wrapping the plank ends: use y=8..11 iron strip
        for (float sign : new float[]{-1.0F, 1.0F}) {
            float cx = sign * CHAIN_X;
            drawBox(poseStack, vc,
                    cx - CLASP_HALF_W, -CLASP_HALF_H, -CLASP_HALF_D,
                    cx + CLASP_HALF_W, CLASP_HALF_H, CLASP_HALF_D,
                    0.0F, 8.0F / 16.0F, 4.0F / 16.0F, 12.0F / 16.0F,
                    0.0F, 8.0F / 16.0F, 8.0F / 16.0F, 11.0F / 16.0F,
                    light, overlay);
        }
    }

    private static void drawBox(PoseStack poseStack, VertexConsumer vc,
                                float x0, float y0, float z0, float x1, float y1, float z1,
                                float topU0, float topV0, float topU1, float topV1,
                                float sideU0, float sideV0, float sideU1, float sideV1,
                                int light, int overlay) {
        Matrix4f m = poseStack.last().pose();
        Matrix3f n = poseStack.last().normal();

        // Top (+Y)
        quad(m, n, vc, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, topU0, topV0, topU1, topV1, 0, 1, 0, light, overlay);
        // Bottom (-Y)
        quad(m, n, vc, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, topU0, topV0, topU1, topV1, 0, -1, 0, light, overlay);
        // South (+Z)
        quad(m, n, vc, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1, sideU0, sideV0, sideU1, sideV1, 0, 0, 1, light, overlay);
        // North (-Z)
        quad(m, n, vc, x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0, sideU0, sideV0, sideU1, sideV1, 0, 0, -1, light, overlay);
        // East (+X)
        quad(m, n, vc, x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0, sideU0, sideV0, sideU1, sideV1, 1, 0, 0, light, overlay);
        // West (-X)
        quad(m, n, vc, x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1, sideU0, sideV0, sideU1, sideV1, -1, 0, 0, light, overlay);
    }

    private static void quadDoubleSided(Matrix4f m, Matrix3f n, VertexConsumer vc,
                                        float x0, float y0, float z0,
                                        float x1, float y1, float z1,
                                        float x2, float y2, float z2,
                                        float x3, float y3, float z3,
                                        float u0, float v0, float u1, float v1,
                                        float nx, float ny, float nz, int light, int overlay) {
        quad(m, n, vc, x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, u0, v0, u1, v1, nx, ny, nz, light, overlay);
        quad(m, n, vc, x1, y1, z1, x0, y0, z0, x3, y3, z3, x2, y2, z2, u1, v0, u0, v1, -nx, -ny, -nz, light, overlay);
    }

    private static void quad(Matrix4f m, Matrix3f n, VertexConsumer vc,
                             float x0, float y0, float z0,
                             float x1, float y1, float z1,
                             float x2, float y2, float z2,
                             float x3, float y3, float z3,
                             float u0, float v0, float u1, float v1,
                             float nx, float ny, float nz, int light, int overlay) {
        vc.vertex(m, x0, y0, z0).color(255, 255, 255, 255).uv(u0, v0).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
        vc.vertex(m, x1, y1, z1).color(255, 255, 255, 255).uv(u1, v0).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
        vc.vertex(m, x2, y2, z2).color(255, 255, 255, 255).uv(u1, v1).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
        vc.vertex(m, x3, y3, z3).color(255, 255, 255, 255).uv(u0, v1).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
    }

    @Override
    public int getViewDistance() {
        return 64;
    }
}
