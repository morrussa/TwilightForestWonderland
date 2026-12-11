package dev.twilightwonderland.client.timestop;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.timestop.TimeStopSphere;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Shader-safe 3D translucent gothic clockwork dome shell, luminous equatorial brass ribbon,
 * wildly spinning clock hands, and chrono HUD framing for active spherical Time Stop domains.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class TimeStopSphereRenderer {

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        List<ClientTimeStopState.ClientZone> zones = ClientTimeStopState.activeZones();
        if (zones.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        float partialTick = event.getPartialTick();

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        Matrix4f mat = poseStack.last().pose();
        Matrix3f normal = poseStack.last().normal();

        // Pass 1: Translucent obsidian-indigo dome shell + glowing golden equatorial clockwork ribbon
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        try {
            for (ClientTimeStopState.ClientZone zone : zones) {
                if (zone.remainingTicks <= 0) continue;
                float elapsed = zone.elapsedTicks + partialTick;
                float scale = TimeStopSphere.expansionScale(elapsed);
                float fade = zone.remainingTicks < 10 ? Mth.clamp(zone.remainingTicks / 10.0F, 0.15F, 1.0F) : 1.0F;
                double r = zone.radius * scale;
                float spin = elapsed * 0.14F;

                drawTranslucentSphereShell(mat, zone.center.x, zone.center.y, zone.center.z, r, fade);
                drawEquatorialRibbon(mat, zone.center.x, zone.center.y, zone.center.z, r, fade, spin);
            }
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        }

        // Pass 2: Crisp gilded clockwork wireframe, hour ticks, meridian arcs, and spinning hands
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());

        for (ClientTimeStopState.ClientZone zone : zones) {
            if (zone.remainingTicks <= 0) continue;
            float elapsed = zone.elapsedTicks + partialTick;
            float scale = TimeStopSphere.expansionScale(elapsed);
            float fade = zone.remainingTicks < 10 ? Mth.clamp(zone.remainingTicks / 10.0F, 0.15F, 1.0F) : 1.0F;
            double r = zone.radius * scale;
            double cx = zone.center.x;
            double cy = zone.center.y;
            double cz = zone.center.z;

            float spin = elapsed * 0.14F;

            // 1. Equatorial golden bezel rings + 12 radial hour ticks
            drawHorizontalRing(lines, mat, normal, cx, cy + 0.18, cz, r, 64, 0.96F, 0.82F, 0.48F, 0.92F * fade);
            drawHorizontalRing(lines, mat, normal, cx, cy - 0.18, cz, r, 64, 0.96F, 0.82F, 0.48F, 0.92F * fade);
            drawHorizontalRing(lines, mat, normal, cx, cy, cz, r * 0.94, 48, 0.64F, 0.78F, 1.00F, 0.68F * fade);
            for (int i = 0; i < 12; i++) {
                double a = (i / 12.0) * Mth.TWO_PI + spin * 0.25;
                double inner = r * (i % 3 == 0 ? 0.82 : 0.89);
                addLine(lines, mat, normal,
                        cx + Math.cos(a) * inner, cy, cz + Math.sin(a) * inner,
                        cx + Math.cos(a) * r, cy, cz + Math.sin(a) * r,
                        0.98F, 0.86F, 0.54F, 0.95F * fade);
            }

            // 2. Latitude bands
            for (double latDeg : new double[]{-60.0, -30.0, 30.0, 60.0}) {
                double latRad = Math.toRadians(latDeg);
                double ringR = r * Math.cos(latRad);
                double ringY = cy + r * Math.sin(latRad);
                float alpha = (float) ((Math.abs(latDeg) > 45.0 ? 0.44 : 0.60) * fade);
                drawHorizontalRing(lines, mat, normal, cx, ringY, cz, ringR, 44, 0.62F, 0.76F, 1.00F, alpha);
            }

            // 3. Rotating meridian arcs (6 great circles)
            for (int m = 0; m < 6; m++) {
                double az = (m / 6.0) * Math.PI + spin * 0.18;
                float gold = (m % 2 == 0) ? 1.0F : 0.0F;
                float cr = Mth.lerp(gold, 0.58F, 0.94F);
                float cg = Mth.lerp(gold, 0.72F, 0.80F);
                float cb = Mth.lerp(gold, 1.00F, 0.46F);
                drawMeridian(lines, mat, normal, cx, cy, cz, r, az, 40, cr, cg, cb, 0.54F * fade);
            }

            // 4. Giant spinning clock hands across the equatorial plane
            double fastHand = -spin * 3.8;
            double slowHand = -spin * 0.65;
            addLine(lines, mat, normal, cx, cy, cz,
                    cx + Math.cos(fastHand) * r * 0.88, cy, cz + Math.sin(fastHand) * r * 0.88,
                    1.00F, 0.88F, 0.56F, 0.78F * fade);
            addLine(lines, mat, normal, cx, cy, cz,
                    cx + Math.cos(slowHand) * r * 0.58, cy, cz + Math.sin(slowHand) * r * 0.58,
                    0.82F, 0.64F, 1.00F, 0.72F * fade);
        }

        poseStack.popPose();
        buffers.endBatch(RenderType.lines());
    }

    private static void drawTranslucentSphereShell(Matrix4f mat, double cx, double cy, double cz, double r, float fade) {
        int stacks = 14;
        int slices = 28;
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < stacks; i++) {
            double lat0 = -Mth.HALF_PI + (i / (double) stacks) * Math.PI;
            double lat1 = -Mth.HALF_PI + ((i + 1) / (double) stacks) * Math.PI;
            double y0 = cy + Math.sin(lat0) * r;
            double y1 = cy + Math.sin(lat1) * r;
            double r0 = Math.cos(lat0) * r;
            double r1 = Math.cos(lat1) * r;

            // Slightly stronger tint near the equator & poles so the spherical boundary is legible even in bright daylight
            float eq0 = 1.0F - (float) Math.abs(Math.sin(lat0));
            float eq1 = 1.0F - (float) Math.abs(Math.sin(lat1));
            float a0 = Mth.lerp(eq0, 0.10F, 0.22F) * fade;
            float a1 = Mth.lerp(eq1, 0.10F, 0.22F) * fade;
            float cr0 = Mth.lerp(eq0, 0.16F, 0.26F), cg0 = Mth.lerp(eq0, 0.22F, 0.28F), cb0 = Mth.lerp(eq0, 0.44F, 0.62F);
            float cr1 = Mth.lerp(eq1, 0.16F, 0.26F), cg1 = Mth.lerp(eq1, 0.22F, 0.28F), cb1 = Mth.lerp(eq1, 0.44F, 0.62F);

            for (int j = 0; j < slices; j++) {
                double lon0 = (j / (double) slices) * Mth.TWO_PI;
                double lon1 = ((j + 1) / (double) slices) * Mth.TWO_PI;
                float x00 = (float) (cx + Math.cos(lon0) * r0);
                float z00 = (float) (cz + Math.sin(lon0) * r0);
                float x10 = (float) (cx + Math.cos(lon1) * r0);
                float z10 = (float) (cz + Math.sin(lon1) * r0);
                float x11 = (float) (cx + Math.cos(lon1) * r1);
                float z11 = (float) (cz + Math.sin(lon1) * r1);
                float x01 = (float) (cx + Math.cos(lon0) * r1);
                float z01 = (float) (cz + Math.sin(lon0) * r1);

                buf.vertex(mat, x00, (float) y0, z00).color(cr0, cg0, cb0, a0).endVertex();
                buf.vertex(mat, x10, (float) y0, z10).color(cr0, cg0, cb0, a0).endVertex();
                buf.vertex(mat, x11, (float) y1, z11).color(cr1, cg1, cb1, a1).endVertex();
                buf.vertex(mat, x01, (float) y1, z01).color(cr1, cg1, cb1, a1).endVertex();
            }
        }
        BufferUploader.drawWithShader(buf.end());
    }

    private static void drawEquatorialRibbon(Matrix4f mat, double cx, double cy, double cz, double r, float fade, float spin) {
        int segs = 48;
        float halfH = 0.22F;
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < segs; i++) {
            double a0 = (i / (double) segs) * Mth.TWO_PI + spin * 0.25;
            double a1 = ((i + 1) / (double) segs) * Mth.TWO_PI + spin * 0.25;
            boolean tick = (i % 4 == 0);
            float cr = tick ? 0.98F : 0.84F;
            float cg = tick ? 0.86F : 0.72F;
            float cb = tick ? 0.50F : 0.42F;
            float alpha = (tick ? 0.46F : 0.20F) * fade;
            float x0 = (float) (cx + Math.cos(a0) * r);
            float z0 = (float) (cz + Math.sin(a0) * r);
            float x1 = (float) (cx + Math.cos(a1) * r);
            float z1 = (float) (cz + Math.sin(a1) * r);
            buf.vertex(mat, x0, (float) (cy - halfH), z0).color(cr, cg, cb, alpha).endVertex();
            buf.vertex(mat, x1, (float) (cy - halfH), z1).color(cr, cg, cb, alpha).endVertex();
            buf.vertex(mat, x1, (float) (cy + halfH), z1).color(cr, cg, cb, alpha).endVertex();
            buf.vertex(mat, x0, (float) (cy + halfH), z0).color(cr, cg, cb, alpha).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        Vec3 eye = mc.player.getEyePosition(event.getPartialTick());
        if (!ClientTimeStopState.isCameraInsideAnyZone(eye)) return;

        GuiGraphics gui = event.getGuiGraphics();
        int w = gui.guiWidth();
        int h = gui.guiHeight();
        int band = Math.max(26, h / 5);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            // Distinct cool chrono-indigo screen wash + deeper twilight-violet top/bottom vignette
            gui.fill(0, 0, w, h, 0x24162042);
            gui.fillGradient(0, 0, w, band, 0x7A0E1432, 0x000E1432);
            gui.fillGradient(0, h - band, w, h, 0x000E1432, 0x7A0E1432);
            // Delicate gilded 00:00 corner hairline accents
            int corner = Math.max(18, Math.min(w, h) / 14);
            int gold = 0x78E8C87A;
            gui.fill(8, 8, 8 + corner, 9, gold);
            gui.fill(8, 8, 9, 8 + corner, gold);
            gui.fill(w - 8 - corner, 8, w - 8, 9, gold);
            gui.fill(w - 9, 8, w - 8, 8 + corner, gold);
            gui.fill(8, h - 9, 8 + corner, h - 8, gold);
            gui.fill(8, h - 8 - corner, 9, h - 8, gold);
            gui.fill(w - 8 - corner, h - 9, w - 8, h - 8, gold);
            gui.fill(w - 9, h - 8 - corner, w - 8, h - 8, gold);
        } finally {
            RenderSystem.disableBlend();
        }
    }

    private static void drawHorizontalRing(VertexConsumer consumer, Matrix4f mat, Matrix3f normal,
                                           double cx, double cy, double cz, double radius, int steps,
                                           float r, float g, float b, float a) {
        for (int i = 0; i < steps; i++) {
            double a0 = (i / (double) steps) * Mth.TWO_PI;
            double a1 = ((i + 1) / (double) steps) * Mth.TWO_PI;
            addLine(consumer, mat, normal,
                    cx + Math.cos(a0) * radius, cy, cz + Math.sin(a0) * radius,
                    cx + Math.cos(a1) * radius, cy, cz + Math.sin(a1) * radius,
                    r, g, b, a);
        }
    }

    private static void drawMeridian(VertexConsumer consumer, Matrix4f mat, Matrix3f normal,
                                     double cx, double cy, double cz, double radius, double azimuth, int steps,
                                     float r, float g, float b, float a) {
        double cosAz = Math.cos(azimuth);
        double sinAz = Math.sin(azimuth);
        for (int i = 0; i < steps; i++) {
            double t0 = (i / (double) steps) * Mth.TWO_PI;
            double t1 = ((i + 1) / (double) steps) * Mth.TWO_PI;
            double h0 = Math.cos(t0) * radius;
            double y0 = Math.sin(t0) * radius;
            double h1 = Math.cos(t1) * radius;
            double y1 = Math.sin(t1) * radius;
            addLine(consumer, mat, normal,
                    cx + h0 * cosAz, cy + y0, cz + h0 * sinAz,
                    cx + h1 * cosAz, cy + y1, cz + h1 * sinAz,
                    r, g, b, a);
        }
    }

    private static void addLine(VertexConsumer consumer, Matrix4f mat, Matrix3f normal,
                                double x0, double y0, double z0, double x1, double y1, double z1,
                                float r, float g, float b, float a) {
        float dx = (float) (x1 - x0);
        float dy = (float) (y1 - y0);
        float dz = (float) (z1 - z0);
        float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 1e-5F ? dx / len : 0.0F;
        float ny = len > 1e-5F ? dy / len : 1.0F;
        float nz = len > 1e-5F ? dz / len : 0.0F;
        consumer.vertex(mat, (float) x0, (float) y0, (float) z0).color(r, g, b, a).normal(normal, nx, ny, nz).endVertex();
        consumer.vertex(mat, (float) x1, (float) y1, (float) z1).color(r, g, b, a).normal(normal, nx, ny, nz).endVertex();
    }

    private TimeStopSphereRenderer() {}
}
