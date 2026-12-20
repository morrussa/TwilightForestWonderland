package dev.twilightwonderland.client.charcoal;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

import java.util.BitSet;

/** Freeze a single ink impression of the actual locked model. No extra world render, GPU
 * readback, glowing flag or live tracking of an enemy that has moved behind a wall. */
final class CharcoalSketch implements MultiBufferSource {
    private static final int W = 56, H = 62;
    private final BitSet ink = new BitSet(W * H);

    CharcoalSketch(LivingEntity target) {
        var pose = new PoseStack();
        float scale = Math.min(44 / Math.max(.5F, target.getBbWidth()), 49 / Math.max(.5F, target.getBbHeight()));
        pose.translate(W * .5F, H * .5F + scale * target.getBbHeight() * .5F, 0);
        pose.scale(scale, -scale, scale);
        var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(target);
        renderer.render(target, target.getYRot(), 1, pose, this, LightTexture.FULL_BRIGHT);
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        // Glint combines two different buffers via VertexMultiConsumer; they must not alias.
        return new InkBuffer(type.mode() == com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS && type.affectsCrumbling());
    }

    private void stamp(float[] x, float[] y) {
        float top = H, bottom = 0;
        for (float v : y) {
            top = Math.min(top, v);
            bottom = Math.max(bottom, v);
        }
        for (int row = Math.max(1, (int) top); row < H - 1 && row + .5F < bottom; row++) {
            float scan = row + .5F, left = W, right = 0;
            for (int i = 0, j = 3; i < 4; j = i++) {
                if ((y[i] > scan) == (y[j] > scan)) continue;
                float u = Mth.lerp((scan - y[i]) / (y[j] - y[i]), x[i], x[j]);
                left = Math.min(left, u);
                right = Math.max(right, u);
            }
            int start = Math.max(1, Math.round(left)), end = Math.min(W - 1, Math.round(right));
            if (start < end) ink.set(row * W + start, row * W + end);
        }
    }

    void draw(GuiGraphics g, float progress, boolean anatomy, int stroke) {
        int line = Math.round(H * progress);
        for (int i = ink.nextSetBit(0); i >= 0; i = ink.nextSetBit(i + 1)) {
            int u = i % W, v = i / W;
            boolean edge = !ink.get(i - 1) || !ink.get(i + 1) || !ink.get(i - W) || !ink.get(i + W);
            int color;
            if (v > line) {
                if (!edge || (u + v) % 3 == 0) continue;
                color = 0x513A3029;
            } else if (edge) {
                color = stroke;
            } else if (anatomy) {
                int d = Math.abs(u - W / 2);
                boolean spine = d <= 1 && v > 17 && v < 43;
                boolean rib = d < 11 && v > 20 && v < 38 && (v - d / 3) % 4 == 0;
                boolean artery = Math.abs(d - Math.abs(v - 31) / 4) <= 1;
                boolean heart = (u - 31) * (u - 31) + (v - 27) * (v - 27) <= 8;
                color = heart ? 0xFFB32431 : spine || rib ? 0xFFF8E5B9 : artery ? 0xFFF5AB42 : 0xC4792D33;
            } else {
                if ((u + v) % 4 != 0 && (u * 2 - v) % 7 != 0) continue;
                color = u < W / 2 ? 0x75483933 : 0xAC392B26;
            }
            g.fill(u, v, u + 1, v + 1, color);
        }
    }

    private final class InkBuffer implements VertexConsumer {
        private final float[] x = new float[4], y = new float[4];
        private final boolean quads;
        private int corner;

        InkBuffer(boolean quads) { this.quads = quads; }

        @Override
        public VertexConsumer vertex(double px, double py, double pz) {
            x[corner] = (float) px;
            y[corner] = (float) py;
            return this;
        }

        @Override
        public void endVertex() {
            if (!quads || ++corner < 4) return;
            corner = 0;
            stamp(x, y);
        }

        @Override public VertexConsumer color(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer uv(float u, float v) { return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
        @Override public VertexConsumer uv2(int u, int v) { return this; }
        @Override public VertexConsumer normal(float a, float b, float c) { return this; }
        @Override public void defaultColor(int r, int g, int b, int a) {}
        @Override public void unsetDefaultColor() {}
    }
}
