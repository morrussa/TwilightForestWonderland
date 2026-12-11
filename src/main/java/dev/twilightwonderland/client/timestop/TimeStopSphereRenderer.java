package dev.twilightwonderland.client.timestop;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.timestop.TimeStopSphere;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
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
 * Shader-safe 3D gothic clockwork dome & subtle chrono HUD vignette for active spherical Time Stop domains.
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
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());

        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        Matrix4f mat = poseStack.last().pose();
        Matrix3f normal = poseStack.last().normal();

        for (ClientTimeStopState.ClientZone zone : zones) {
            if (zone.remainingTicks <= 0) continue;
            float elapsed = zone.elapsedTicks + partialTick;
            float scale = TimeStopSphere.expansionScale(elapsed);
            float fade = zone.remainingTicks < 10 ? Mth.clamp(zone.remainingTicks / 10.0F, 0.15F, 1.0F) : 1.0F;
            double r = zone.radius * scale;
            double cx = zone.center.x;
            double cy = zone.center.y;
            double cz = zone.center.z;

            // Wildly spinning clockwork angle matching the pocket watch needle!
            float spin = elapsed * 0.14F;

            // 1. Equatorial golden clockwork ring + 12 radial hour ticks
            drawHorizontalRing(lines, mat, normal, cx, cy, cz, r, 64, 0.92F, 0.78F, 0.45F, 0.88F * fade);
            drawHorizontalRing(lines, mat, normal, cx, cy, cz, r * 0.96, 48, 0.62F, 0.74F, 1.00F, 0.58F * fade);
            for (int i = 0; i < 12; i++) {
                double a = (i / 12.0) * Mth.TWO_PI + spin * 0.25;
                double inner = r * (i % 3 == 0 ? 0.86 : 0.91);
                addLine(lines, mat, normal,
                        cx + Math.cos(a) * inner, cy, cz + Math.sin(a) * inner,
                        cx + Math.cos(a) * r, cy, cz + Math.sin(a) * r,
                        0.96F, 0.84F, 0.52F, 0.90F * fade);
            }

            // 2. Latitude bands forming a clean translucent celestial-clock sphere
            for (double latDeg : new double[]{-60.0, -30.0, 30.0, 60.0}) {
                double latRad = Math.toRadians(latDeg);
                double ringR = r * Math.cos(latRad);
                double ringY = cy + r * Math.sin(latRad);
                float alpha = (float) ((Math.abs(latDeg) > 45.0 ? 0.36 : 0.50) * fade);
                drawHorizontalRing(lines, mat, normal, cx, ringY, cz, ringR, 44, 0.58F, 0.72F, 0.98F, alpha);
            }

            // 3. Rotating meridian arcs (6 great circles)
            for (int m = 0; m < 6; m++) {
                double az = (m / 6.0) * Math.PI + spin * 0.18;
                float gold = (m % 2 == 0) ? 1.0F : 0.0F;
                float cr = Mth.lerp(gold, 0.55F, 0.88F);
                float cg = Mth.lerp(gold, 0.68F, 0.74F);
                float cb = Mth.lerp(gold, 0.98F, 0.44F);
                drawMeridian(lines, mat, normal, cx, cy, cz, r, az, 40, cr, cg, cb, 0.44F * fade);
            }

            // 4. Giant spinning clock hands across the equatorial plane
            double fastHand = -spin * 3.8;
            double slowHand = -spin * 0.65;
            addLine(lines, mat, normal, cx, cy, cz,
                    cx + Math.cos(fastHand) * r * 0.84, cy, cz + Math.sin(fastHand) * r * 0.84,
                    0.98F, 0.86F, 0.56F, 0.55F * fade);
            addLine(lines, mat, normal, cx, cy, cz,
                    cx + Math.cos(slowHand) * r * 0.52, cy, cz + Math.sin(slowHand) * r * 0.52,
                    0.78F, 0.62F, 0.96F, 0.52F * fade);
        }

        poseStack.popPose();
        buffers.endBatch(RenderType.lines());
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
        int band = Math.max(20, h / 6);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            // Subtle cool chrono-indigo peripheral rim & gentle tint so the frozen domain feels unmistakable
            gui.fill(0, 0, w, h, 0x161B223C);
            gui.fillGradient(0, 0, w, band, 0x55121830, 0x00121830);
            gui.fillGradient(0, h - band, w, h, 0x00121830, 0x55121830);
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
