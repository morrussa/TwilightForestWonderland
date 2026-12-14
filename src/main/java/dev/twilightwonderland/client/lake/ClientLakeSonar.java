package dev.twilightwonderland.client.lake;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.lake.LakeSonarNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Client-side 3D Tracer Sonar renderer:
 * - Draws an expanding golden-cyan acoustic pulse ring through dark water.
 * - Highlights sunken loot chests (warm gold), Tear Crystals & Ward Drain Grates (ice cyan),
 *   Tear Vents (soft seafoam), and submerged living entities (coral rose) cleanly through water.
 * - Temporarily boosts underwater fog clarity via {@link #activeClarityBoost()}.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class ClientLakeSonar {
    private static final int MAX_ACTIVE_PULSES = 4;
    private static final List<SonarPulse> PULSES = new ArrayList<>();
    private static ClientLevel currentLevel;

    public static void onSonarPulse(LakeSonarNetwork.SonarPulsePacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        syncLevel(mc.level);
        if (PULSES.size() >= MAX_ACTIVE_PULSES) {
            PULSES.remove(0);
        }
        PULSES.add(new SonarPulse(
                packet.center(),
                packet.radius(),
                packet.durationTicks(),
                packet.lootPositions(),
                packet.crystalPositions(),
                packet.ventPositions(),
                packet.entityIds(),
                packet.ghostPositions()));
    }

    /** Returns a 0..1 clarity boost factor used by {@link ClientLakeAtmosphere} during sonar pings. */
    public static float activeClarityBoost() {
        if (PULSES.isEmpty()) return 0.0F;
        float best = 0.0F;
        for (SonarPulse pulse : PULSES) {
            float remaining = 1.0F - ((float) pulse.age / Math.max(1, pulse.duration));
            float factor = Mth.clamp(remaining * 1.4F, 0.0F, 1.0F);
            if (factor > best) best = factor;
        }
        return best;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clear();
            return;
        }
        syncLevel(mc.level);
        if (mc.isPaused()) return;
        for (Iterator<SonarPulse> it = PULSES.iterator(); it.hasNext(); ) {
            SonarPulse pulse = it.next();
            if (++pulse.age >= pulse.duration) {
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (PULSES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;

        Vec3 camPos = event.getCamera().getPosition();
        float partialTick = event.getPartialTick();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        pose.pushPose();
        pose.translate(-camPos.x, -camPos.y, -camPos.z);

        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());

        for (SonarPulse pulse : PULSES) {
            renderPulse(pose, lines, level, pulse, partialTick);
        }

        buffers.endBatch(RenderType.lines());
        RenderSystem.enableDepthTest();
        pose.popPose();
    }

    private static void renderPulse(PoseStack pose, VertexConsumer lines, ClientLevel level,
                                    SonarPulse pulse, float partialTick) {
        float age = pulse.age + partialTick;
        float progress = Mth.clamp(age / Math.max(1.0F, pulse.duration), 0.0F, 1.0F);
        // Fast initial wave expansion (first 24 ticks), followed by lingering target outlines
        float waveT = Mth.clamp(age / 24.0F, 0.0F, 1.0F);
        float currentWaveRadius = pulse.radius * waveT;
        float targetAlpha = progress < 0.72F ? 0.88F : Mth.clamp((1.0F - progress) / 0.28F, 0.0F, 1.0F) * 0.88F;

        // 1. Expanding horizontal & vertical sonar acoustic wave rings
        if (waveT < 1.0F) {
            float ringAlpha = (1.0F - waveT) * 0.90F;
            drawHorizontalRing(pose, lines, pulse.center, currentWaveRadius, 36, 1.0F, 0.86F, 0.42F, ringAlpha);
            drawHorizontalRing(pose, lines, pulse.center.add(0.0D, 0.35D, 0.0D), currentWaveRadius * 0.82F, 28,
                    0.46F, 0.92F, 1.0F, ringAlpha * 0.72F);
        }

        if (targetAlpha <= 0.02F) return;

        // 2. Highlight loot chests/barrels in luminous warm gold once the wave reaches them
        for (BlockPos pos : pulse.lootPositions) {
            if (Vec3.atCenterOf(pos).distanceTo(pulse.center) <= currentWaveRadius + 1.5D) {
                AABB box = new AABB(pos).inflate(0.03D);
                LevelRenderer.renderLineBox(pose, lines, box, 1.0F, 0.84F, 0.30F, targetAlpha);
                drawBeaconTick(pose, lines, Vec3.atCenterOf(pos), 1.6D, 1.0F, 0.88F, 0.42F, targetAlpha * 0.75F);
            }
        }

        // 3. Highlight Tear Crystals & Ward Drain Grates in crisp pale cyan
        for (BlockPos pos : pulse.crystalPositions) {
            if (Vec3.atCenterOf(pos).distanceTo(pulse.center) <= currentWaveRadius + 1.5D) {
                AABB box = new AABB(pos).deflate(0.10D);
                LevelRenderer.renderLineBox(pose, lines, box, 0.45F, 0.92F, 1.0F, targetAlpha * 0.85F);
            }
        }

        // 4. Highlight Abyssal Tear Vents in luminous seafoam
        for (BlockPos pos : pulse.ventPositions) {
            if (Vec3.atCenterOf(pos).distanceTo(pulse.center) <= currentWaveRadius + 1.5D) {
                AABB box = new AABB(pos).inflate(0.02D);
                LevelRenderer.renderLineBox(pose, lines, box, 0.50F, 1.0F, 0.82F, targetAlpha * 0.78F);
                drawBeaconTick(pose, lines, Vec3.atCenterOf(pos).add(0.0D, 0.5D, 0.0D), 3.0D,
                        0.50F, 1.0F, 0.82F, targetAlpha * 0.50F);
            }
        }

        // 5. Highlight submerged living entities in pale rose-coral
        for (int entityId : pulse.entityIds) {
            Entity entity = level.getEntity(entityId);
            if (entity != null && entity.isAlive()
                    && entity.position().distanceTo(pulse.center) <= currentWaveRadius + 2.0D) {
                AABB box = entity.getBoundingBox().inflate(0.06D);
                LevelRenderer.renderLineBox(pose, lines, box, 1.0F, 0.48F, 0.58F, targetAlpha * 0.90F);
            }
        }

        // 6. Silent crouched humanoid ghost echo inside a deep Sunken Sanctum vault (zero jumpscare)
        for (Vec3 ghost : pulse.ghostPositions) {
            if (ghost.distanceTo(pulse.center) <= currentWaveRadius + 3.0D) {
                float breathe = 0.72F + 0.28F * Mth.sin(age * 0.16F);
                float ga = targetAlpha * 0.78F * breathe;
                AABB seatedBody = new AABB(
                        ghost.x - 0.28D, ghost.y, ghost.z - 0.28D,
                        ghost.x + 0.28D, ghost.y + 0.62D, ghost.z + 0.28D);
                AABB seatedHead = new AABB(
                        ghost.x - 0.18D, ghost.y + 0.62D, ghost.z - 0.18D,
                        ghost.x + 0.18D, ghost.y + 0.98D, ghost.z + 0.18D);
                LevelRenderer.renderLineBox(pose, lines, seatedBody, 0.58F, 0.88F, 0.94F, ga);
                LevelRenderer.renderLineBox(pose, lines, seatedHead, 0.78F, 0.94F, 1.0F, ga * 0.92F);
                drawBeaconTick(pose, lines, ghost.add(0.0D, 1.00D, 0.0D), 1.4D, 0.62F, 0.86F, 0.96F, ga * 0.55F);
            }
        }
    }

    private static void drawHorizontalRing(PoseStack pose, VertexConsumer lines, Vec3 center,
                                           float radius, int segments, float r, float g, float b, float a) {
        if (radius < 0.2F || a <= 0.01F) return;
        Matrix4f mat = pose.last().pose();
        Matrix3f norm = pose.last().normal();
        for (int i = 0; i < segments; i++) {
            double a0 = (Mth.TWO_PI * i) / segments;
            double a1 = (Mth.TWO_PI * (i + 1)) / segments;
            float x0 = (float) (center.x + Math.cos(a0) * radius);
            float z0 = (float) (center.z + Math.sin(a0) * radius);
            float x1 = (float) (center.x + Math.cos(a1) * radius);
            float z1 = (float) (center.z + Math.sin(a1) * radius);
            float y = (float) center.y;
            lines.vertex(mat, x0, y, z0).color(r, g, b, a).normal(norm, 0.0F, 1.0F, 0.0F).endVertex();
            lines.vertex(mat, x1, y, z1).color(r, g, b, a).normal(norm, 0.0F, 1.0F, 0.0F).endVertex();
        }
    }

    private static void drawBeaconTick(PoseStack pose, VertexConsumer lines, Vec3 base, double height,
                                       float r, float g, float b, float a) {
        Matrix4f mat = pose.last().pose();
        Matrix3f norm = pose.last().normal();
        lines.vertex(mat, (float) base.x, (float) base.y, (float) base.z)
                .color(r, g, b, a).normal(norm, 0.0F, 1.0F, 0.0F).endVertex();
        lines.vertex(mat, (float) base.x, (float) (base.y + height), (float) base.z)
                .color(r, g, b, 0.0F).normal(norm, 0.0F, 1.0F, 0.0F).endVertex();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    private static void syncLevel(ClientLevel level) {
        if (currentLevel != level) {
            clear();
            currentLevel = level;
        }
    }

    private static void clear() {
        PULSES.clear();
        currentLevel = null;
    }

    private static final class SonarPulse {
        final Vec3 center;
        final float radius;
        final int duration;
        final List<BlockPos> lootPositions;
        final List<BlockPos> crystalPositions;
        final List<BlockPos> ventPositions;
        final List<Integer> entityIds;
        final List<Vec3> ghostPositions;
        int age;

        SonarPulse(Vec3 center, float radius, int duration,
                   List<BlockPos> lootPositions, List<BlockPos> crystalPositions,
                   List<BlockPos> ventPositions, List<Integer> entityIds,
                   List<Vec3> ghostPositions) {
            this.center = center;
            this.radius = radius;
            this.duration = duration;
            this.lootPositions = lootPositions;
            this.crystalPositions = crystalPositions;
            this.ventPositions = ventPositions;
            this.entityIds = entityIds;
            this.ghostPositions = ghostPositions;
        }
    }

    private ClientLakeSonar() {}
}
