package dev.twilightwonderland.client.boat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Watertight, solid-thickness origami paper boat geometry with strict 16px-per-block Minecraft pixel-art UVs.
 * <ul>
 *   <li>All hull panels share exact vertices across bow, waist, midship, and stern (zero cracks or leaking sides).</li>
 *   <li>Real ~1.4 px wall thickness and ~1.8 px solid floor so it reads with Minecraft solidity rather than thin sheets.</li>
 *   <li>Continuous folded outer cuff/brim wrapped seamlessly around both flanks.</li>
 *   <li>Dynamic central triangular origami peak: kisses shut into a classic pyramid when empty and hinges cleanly
 *       outward from its floor crease when boarded.</li>
 *   <li>Matching tapered interior {@code waterMask} quad strip for {@code RenderType.waterMask()}.</li>
 * </ul>
 */
public final class PaperBoatModel {
    public static final ResourceLocation TEXTURE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/paper_boat.png");

    private static final float PX = 1.0F / 16.0F;
    private static final float INV_TEX = 1.0F / 64.0F;

    private static final float PEAK_HINGE_X = 4.6F;
    private static final float PEAK_HINGE_Y = 1.8F;
    private static final float PEAK_HEIGHT = 12.6F;
    private static final float PEAK_HALF_Z = 7.4F;
    private static final float PEAK_THICKNESS = 1.0F;
    private static final float PEAK_CLOSED_DEG = 19.0F;
    private static final float PEAK_OPEN_DEG = -10.0F;

    // Shared watertight hull stations along Z from bow (-Z) to stern (+Z): {halfWidthX, y, z} in pixels.
    private static final float[][] BOT = {
            {0.0F, 2.2F, -14.5F},
            {5.5F, 0.0F, -8.0F},
            {6.5F, 0.0F, 0.0F},
            {5.5F, 0.0F, 8.0F},
            {0.0F, 2.2F, 14.5F}
    };
    private static final float[][] TOP_OUT = {
            {0.5F, 10.6F, -18.0F},
            {7.4F, 6.8F, -9.0F},
            {9.2F, 5.8F, 0.0F},
            {7.4F, 6.8F, 9.0F},
            {0.5F, 10.6F, 18.0F}
    };
    private static final float[][] TOP_IN = {
            {0.0F, 10.6F, -16.8F},
            {6.0F, 6.8F, -8.6F},
            {7.8F, 5.8F, 0.0F},
            {6.0F, 6.8F, 8.6F},
            {0.0F, 10.6F, 16.8F}
    };
    private static final float[][] FLR_IN = {
            {0.0F, 3.5F, -13.4F},
            {4.5F, 1.8F, -7.5F},
            {5.5F, 1.8F, 0.0F},
            {4.5F, 1.8F, 7.5F},
            {0.0F, 3.5F, 13.4F}
    };
    private static final float[][] CUFF_TOP = {
            {0.65F, 5.6F, -16.0F},
            {7.5F, 4.4F, -8.7F},
            {9.25F, 4.0F, 0.0F},
            {7.5F, 4.4F, 8.7F},
            {0.65F, 5.6F, 16.0F}
    };
    private static final float[][] CUFF_BOT = {
            {0.35F, 2.5F, -14.7F},
            {6.2F, 0.5F, -8.1F},
            {7.2F, 0.4F, 0.0F},
            {6.2F, 0.5F, 8.1F},
            {0.35F, 2.5F, 14.7F}
    };
    private static final float[][] CUFF_IN = {
            {0.3F, 5.5F, -15.7F},
            {6.4F, 4.3F, -8.5F},
            {8.0F, 3.9F, 0.0F},
            {6.4F, 4.3F, 8.5F},
            {0.3F, 5.5F, 15.7F}
    };
    private static final float[] U_STATIONS = {0.0F, 9.0F, 18.0F, 27.0F, 36.0F};

    private static final List<Quad> HULL_QUADS = buildStaticHullQuads();
    private static final List<Quad> WATER_MASK_QUADS = buildWaterMaskQuads();

    public record Quad(
            float x0, float y0, float z0, float u0, float v0,
            float x1, float y1, float z1, float u1, float v1,
            float x2, float y2, float z2, float u2, float v2,
            float x3, float y3, float z3, float u3, float v3,
            float nx, float ny, float nz
    ) {}

    public int staticQuadCount() {
        return HULL_QUADS.size();
    }

    public int waterMaskQuadCount() {
        return WATER_MASK_QUADS.size();
    }

    public void renderOrigami(PoseStack poseStack, VertexConsumer consumer, int light, int overlay,
                              float red, float green, float blue, float alpha,
                              float openAmount, float flutterDeg) {
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        Matrix3f normalMat = pose.normal();

        for (Quad q : HULL_QUADS) {
            emitQuad(mat, normalMat, consumer, q, red, green, blue, alpha, overlay, light);
        }

        // Dynamic central origami triangular peaks hinged along the inner floor crease
        float leanDeg = Mth.lerp(Mth.clamp(openAmount, 0.0F, 1.0F), PEAK_CLOSED_DEG, PEAK_OPEN_DEG) + flutterDeg;
        float leanRad = leanDeg * Mth.DEG_TO_RAD;
        float cos = Mth.cos(leanRad);
        float sin = Mth.sin(leanRad);
        float halfT = PEAK_THICKNESS * 0.5F;

        for (int sgn : new int[] {1, -1}) {
            float[] of = peakPoint(sgn, halfT, 0.0F, -PEAK_HALF_Z, cos, sin);
            float[] oa = peakPoint(sgn, halfT, 0.0F, PEAK_HALF_Z, cos, sin);
            float[] op = peakPoint(sgn, halfT, PEAK_HEIGHT, 0.0F, cos, sin);

            float[] inf = peakPoint(sgn, -halfT, 0.0F, -PEAK_HALF_Z, cos, sin);
            float[] ina = peakPoint(sgn, -halfT, 0.0F, PEAK_HALF_Z, cos, sin);
            float[] inp = peakPoint(sgn, -halfT, PEAK_HEIGHT, 0.0F, cos, sin);

            float outNx = sgn * cos;
            float outNy = sin;
            emitOrientedTri(mat, normalMat, consumer, op, of, oa,
                    50.0F, 1.0F, 38.0F, 22.0F, 62.0F, 22.0F,
                    outNx, outNy, 0.0F, red, green, blue, alpha, overlay, light);
            emitOrientedTri(mat, normalMat, consumer, inp, ina, inf,
                    50.0F, 1.0F, 62.0F, 22.0F, 38.0F, 22.0F,
                    -outNx, -outNy, 0.0F, red, green, blue, alpha, overlay, light);
            // Crisp 1px slanted front & rear folded edges
            emitOrientedQuad(mat, normalMat, consumer, inp, inf, of, op,
                    38.0F, 25.0F, 38.0F, 38.0F, 40.0F, 38.0F, 40.0F, 25.0F,
                    0.0F, 0.5F, -1.0F, red, green, blue, alpha, overlay, light);
            emitOrientedQuad(mat, normalMat, consumer, op, oa, ina, inp,
                    38.0F, 25.0F, 38.0F, 38.0F, 40.0F, 38.0F, 40.0F, 25.0F,
                    0.0F, 0.5F, 1.0F, red, green, blue, alpha, overlay, light);
        }
    }

    public void renderWaterMask(PoseStack poseStack, VertexConsumer consumer) {
        Matrix4f mat = poseStack.last().pose();
        for (Quad q : WATER_MASK_QUADS) {
            consumer.vertex(mat, q.x0, q.y0, q.z0).endVertex();
            consumer.vertex(mat, q.x1, q.y1, q.z1).endVertex();
            consumer.vertex(mat, q.x2, q.y2, q.z2).endVertex();
            consumer.vertex(mat, q.x3, q.y3, q.z3).endVertex();
        }
    }

    private static float[] peakPoint(int sgn, float lxOut, float ly, float lz, float cos, float sin) {
        float wx = sgn * (PEAK_HINGE_X + lxOut * cos - ly * sin);
        float wy = PEAK_HINGE_Y + lxOut * sin + ly * cos;
        return new float[] {wx, wy, lz};
    }

    private static List<Quad> buildStaticHullQuads() {
        List<Quad> quads = new ArrayList<>(96);

        // 1. Watertight outer flanks, inner walls, and solid 1.4px top rim
        for (int sgn : new int[] {1, -1}) {
            float sx = (float) sgn;
            for (int i = 0; i < 4; i++) {
                float u0 = U_STATIONS[i];
                float u1 = U_STATIONS[i + 1];
                float[] bo0 = pt(BOT, i, sgn), bo1 = pt(BOT, i + 1, sgn);
                float[] to0 = pt(TOP_OUT, i, sgn), to1 = pt(TOP_OUT, i + 1, sgn);
                float[] ti0 = pt(TOP_IN, i, sgn), ti1 = pt(TOP_IN, i + 1, sgn);
                float[] fi0 = pt(FLR_IN, i, sgn), fi1 = pt(FLR_IN, i + 1, sgn);

                quads.add(orientedQuad(to0, to1, bo1, bo0, u0, 0, u1, 0, u1, 11, u0, 11, sx, 0, 0));
                quads.add(orientedQuad(ti0, fi0, fi1, ti1, u0, 12, u0, 23, u1, 23, u1, 12, -sx, 0, 0));
                quads.add(orientedQuad(ti0, to0, to1, ti1, 38, 25, 38, 27, 56, 27, 56, 25, 0, 1, 0));
            }
        }

        // Bow & stern 1px prow spine end-caps + airtight top triangular tip closures
        quads.add(orientedQuad(pt(TOP_OUT, 0, -1), pt(TOP_OUT, 0, 1), pt(BOT, 0, 1), pt(BOT, 0, -1),
                38, 25, 40, 25, 40, 35, 38, 35, 0, 0, -1));
        quads.add(orientedQuad(pt(TOP_OUT, 4, 1), pt(TOP_OUT, 4, -1), pt(BOT, 4, -1), pt(BOT, 4, 1),
                38, 25, 40, 25, 40, 35, 38, 35, 0, 0, 1));
        quads.add(orientedTri(pt(TOP_OUT, 0, 1), pt(TOP_OUT, 0, -1), pt(TOP_IN, 0, 1),
                38, 25, 40, 25, 39, 27, 0, 1, 0));
        quads.add(orientedTri(pt(TOP_OUT, 4, -1), pt(TOP_OUT, 4, 1), pt(TOP_IN, 4, 1),
                38, 25, 40, 25, 39, 27, 0, 1, 0));

        // 2. Watertight inner floor (+Y) and outer underside (-Y)
        for (int i = 0; i < 4; i++) {
            float u0 = U_STATIONS[i];
            float u1 = U_STATIONS[i + 1];
            float[] fl0 = pt(FLR_IN, i, 1), fr0 = pt(FLR_IN, i, -1);
            float[] fl1 = pt(FLR_IN, i + 1, 1), fr1 = pt(FLR_IN, i + 1, -1);
            float vl0 = 34.0F + FLR_IN[i][0], vr0 = 34.0F - FLR_IN[i][0];
            float vl1 = 34.0F + FLR_IN[i + 1][0], vr1 = 34.0F - FLR_IN[i + 1][0];
            quads.add(orientedQuad(fl0, fl1, fr1, fr0, u0, vl0, u1, vl1, u1, vr1, u0, vr0, 0, 1, 0));

            float[] bl0 = pt(BOT, i, 1), br0 = pt(BOT, i, -1);
            float[] bl1 = pt(BOT, i + 1, 1), br1 = pt(BOT, i + 1, -1);
            float vbl0 = 34.0F + BOT[i][0], vbr0 = 34.0F - BOT[i][0];
            float vbl1 = 34.0F + BOT[i + 1][0], vbr1 = 34.0F - BOT[i + 1][0];
            quads.add(orientedQuad(br0, br1, bl1, bl0, u0, vbr0, u1, vbr1, u1, vbl1, u0, vbl0, 0, -1, 0));
        }

        // 3. Signature continuous folded outer origami cuff / brim (wrapped seamlessly along both flanks)
        for (int sgn : new int[] {1, -1}) {
            float sx = (float) sgn;
            for (int i = 0; i < 4; i++) {
                float u0 = U_STATIONS[i];
                float u1 = U_STATIONS[i + 1];
                float[] ct0 = pt(CUFF_TOP, i, sgn), ct1 = pt(CUFF_TOP, i + 1, sgn);
                float[] cb0 = pt(CUFF_BOT, i, sgn), cb1 = pt(CUFF_BOT, i + 1, sgn);
                float[] ci0 = pt(CUFF_IN, i, sgn), ci1 = pt(CUFF_IN, i + 1, sgn);
                float[] bo0 = pt(BOT, i, sgn), bo1 = pt(BOT, i + 1, sgn);

                quads.add(orientedQuad(ct0, ct1, cb1, cb0, u0, 44, u1, 44, u1, 52, u0, 52, sx, 0, 0));
                quads.add(orientedQuad(ci0, ct0, ct1, ci1, u0, 44, u0, 45.5F, u1, 45.5F, u1, 44, 0, 1, 0));
                quads.add(orientedQuad(cb0, bo0, bo1, cb1, u0, 51, u0, 53, u1, 53, u1, 51, 0, -1, 0));
            }
            // Close the tiny bow & stern cuff end-tabs cleanly into the prow spine
            quads.add(orientedQuad(pt(CUFF_TOP, 0, sgn), pt(CUFF_BOT, 0, sgn), pt(BOT, 0, sgn), pt(CUFF_IN, 0, sgn),
                    0, 44, 0, 52, 2, 52, 2, 44, 0, 0, -1));
            quads.add(orientedQuad(pt(CUFF_TOP, 4, sgn), pt(CUFF_IN, 4, sgn), pt(BOT, 4, sgn), pt(CUFF_BOT, 4, sgn),
                    34, 44, 36, 44, 36, 52, 34, 52, 0, 0, 1));
        }

        return List.copyOf(quads);
    }

    private static List<Quad> buildWaterMaskQuads() {
        // Tapered water-occluding cap matching the interior cockpit silhouette so water never renders inside the hull.
        List<Quad> mask = new ArrayList<>(4);
        float[][] ring = {
                {0.0F, 4.6F, -14.2F},
                {5.4F, 4.6F, -8.2F},
                {7.2F, 4.6F, 0.0F},
                {5.4F, 4.6F, 8.2F},
                {0.0F, 4.6F, 14.2F}
        };
        for (int i = 0; i < 4; i++) {
            float[] l0 = pt(ring, i, 1), r0 = pt(ring, i, -1);
            float[] l1 = pt(ring, i + 1, 1), r1 = pt(ring, i + 1, -1);
            mask.add(orientedQuad(l0, l1, r1, r0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0));
        }
        return List.copyOf(mask);
    }

    private static float[] pt(float[][] stations, int i, int sgn) {
        return new float[] {stations[i][0] * sgn, stations[i][1], stations[i][2]};
    }

    private static Quad orientedQuad(float[] p0, float[] p1, float[] p2, float[] p3,
                                     float u0, float v0, float u1, float v1,
                                     float u2, float v2, float u3, float v3,
                                     float ex, float ey, float ez) {
        float[] n = cross(p1[0] - p0[0], p1[1] - p0[1], p1[2] - p0[2],
                p2[0] - p0[0], p2[1] - p0[1], p2[2] - p0[2]);
        boolean flip = (n[0] * ex + n[1] * ey + n[2] * ez) < 0.0F;
        if (flip) {
            n[0] = -n[0];
            n[1] = -n[1];
            n[2] = -n[2];
        }
        float len = Mth.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
        float nx = len > 1.0E-5F ? n[0] / len : ex;
        float ny = len > 1.0E-5F ? n[1] / len : ey;
        float nz = len > 1.0E-5F ? n[2] / len : ez;

        if (flip) {
            return new Quad(
                    p0[0] * PX, p0[1] * PX, p0[2] * PX, u0 * INV_TEX, v0 * INV_TEX,
                    p3[0] * PX, p3[1] * PX, p3[2] * PX, u3 * INV_TEX, v3 * INV_TEX,
                    p2[0] * PX, p2[1] * PX, p2[2] * PX, u2 * INV_TEX, v2 * INV_TEX,
                    p1[0] * PX, p1[1] * PX, p1[2] * PX, u1 * INV_TEX, v1 * INV_TEX,
                    nx, ny, nz);
        }
        return new Quad(
                p0[0] * PX, p0[1] * PX, p0[2] * PX, u0 * INV_TEX, v0 * INV_TEX,
                p1[0] * PX, p1[1] * PX, p1[2] * PX, u1 * INV_TEX, v1 * INV_TEX,
                p2[0] * PX, p2[1] * PX, p2[2] * PX, u2 * INV_TEX, v2 * INV_TEX,
                p3[0] * PX, p3[1] * PX, p3[2] * PX, u3 * INV_TEX, v3 * INV_TEX,
                nx, ny, nz);
    }

    private static Quad orientedTri(float[] p0, float[] p1, float[] p2,
                                    float u0, float v0, float u1, float v1, float u2, float v2,
                                    float ex, float ey, float ez) {
        return orientedQuad(p0, p1, p2, p2, u0, v0, u1, v1, u2, v2, u2, v2, ex, ey, ez);
    }

    private static void emitOrientedQuad(Matrix4f mat, Matrix3f normalMat, VertexConsumer consumer,
                                         float[] p0, float[] p1, float[] p2, float[] p3,
                                         float u0, float v0, float u1, float v1,
                                         float u2, float v2, float u3, float v3,
                                         float ex, float ey, float ez,
                                         float r, float g, float b, float a, int overlay, int light) {
        Quad q = orientedQuad(p0, p1, p2, p3, u0, v0, u1, v1, u2, v2, u3, v3, ex, ey, ez);
        emitQuad(mat, normalMat, consumer, q, r, g, b, a, overlay, light);
    }

    private static void emitOrientedTri(Matrix4f mat, Matrix3f normalMat, VertexConsumer consumer,
                                        float[] p0, float[] p1, float[] p2,
                                        float u0, float v0, float u1, float v1, float u2, float v2,
                                        float ex, float ey, float ez,
                                        float r, float g, float b, float a, int overlay, int light) {
        Quad q = orientedTri(p0, p1, p2, u0, v0, u1, v1, u2, v2, ex, ey, ez);
        emitQuad(mat, normalMat, consumer, q, r, g, b, a, overlay, light);
    }

    private static void emitQuad(Matrix4f mat, Matrix3f normalMat, VertexConsumer consumer, Quad q,
                                 float r, float g, float b, float a, int overlay, int light) {
        consumer.vertex(mat, q.x0, q.y0, q.z0).color(r, g, b, a).uv(q.u0, q.v0)
                .overlayCoords(overlay).uv2(light).normal(normalMat, q.nx, q.ny, q.nz).endVertex();
        consumer.vertex(mat, q.x1, q.y1, q.z1).color(r, g, b, a).uv(q.u1, q.v1)
                .overlayCoords(overlay).uv2(light).normal(normalMat, q.nx, q.ny, q.nz).endVertex();
        consumer.vertex(mat, q.x2, q.y2, q.z2).color(r, g, b, a).uv(q.u2, q.v2)
                .overlayCoords(overlay).uv2(light).normal(normalMat, q.nx, q.ny, q.nz).endVertex();
        consumer.vertex(mat, q.x3, q.y3, q.z3).color(r, g, b, a).uv(q.u3, q.v3)
                .overlayCoords(overlay).uv2(light).normal(normalMat, q.nx, q.ny, q.nz).endVertex();
    }

    private static float[] cross(float ax, float ay, float az, float bx, float by, float bz) {
        return new float[] {
                ay * bz - az * by,
                az * bx - ax * bz,
                ax * by - ay * bx
        };
    }
}
