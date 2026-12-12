package dev.twilightwonderland.client.hallucination;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;

/**
 * Module B (Pure Client-Side Ground Pollution):
 * Reuses the NagaBloodRenderer terrain-conforming translucent decal approach with ZERO server
 * entities and ZERO custom shaders (100% Oculus/Iris & Embeddium compatible):
 * 1) Behind-you Blood Stains & Drag Smears: appear silently on ground behind your back so you only
 *    discover them when turning around.
 * 2) Reverse Wet Footprints: appear along your recent trail behind you with toes pointing BACKWARD
 *    at your heels. Instantly evaporate when Batch 115 sedatives are taken.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class HallucinationDecalRenderer {
    private static final ResourceLocation[] BLOOD_TEXTURES = {
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/naga_blood_0.png"),
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/naga_blood_1.png"),
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/naga_blood_2.png"),
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/naga_blood_3.png"),
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/hallucination/blood_drag.png")
    };
    private static final ResourceLocation FOOTPRINT_LEFT =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/hallucination/reverse_footprint_left.png");
    private static final ResourceLocation FOOTPRINT_RIGHT =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/hallucination/reverse_footprint_right.png");

    private static final int MAX_DECALS = 28;
    private static final List<GroundDecal> DECALS = new ArrayList<>();
    private static final Deque<TrailPoint> TRAIL = new ArrayDeque<>();
    private static int lastClearGen = -1;
    private static int stainCooldown = 90;
    private static int footprintCooldown = 45;
    private static boolean nextFootLeft = true;
    private static Vec3 lastTrailPos = Vec3.ZERO;

    private record TrailPoint(Vec3 pos, float yawRad) {}

    private static final class GroundDecal {
        final ResourceLocation texture;
        final Vec3 center;
        final float radius;
        final float yawRad;
        final long bornTick;
        final int maxAge;
        final float maxAlpha;

        GroundDecal(ResourceLocation texture, Vec3 center, float radius, float yawRad,
                    long bornTick, int maxAge, float maxAlpha) {
            this.texture = texture;
            this.center = center;
            this.radius = radius;
            this.yawRad = yawRad;
            this.bornTick = bornTick;
            this.maxAge = maxAge;
            this.maxAlpha = maxAlpha;
        }
    }

    private static void checkClear() {
        int gen = ClientHallucinationState.clearGeneration();
        if (gen != lastClearGen) {
            lastClearGen = gen;
            DECALS.clear();
            TRAIL.clear();
            stainCooldown = 70;
            footprintCooldown = 35;
        }
    }

    public static void spawnStainAt(Level level, Vec3 pos, boolean drag) {
        if (DECALS.size() >= MAX_DECALS) DECALS.remove(0);
        Vec3 ground = snapToGround(level, pos);
        if (ground == null) return;
        ResourceLocation tex = drag
                ? BLOOD_TEXTURES[4]
                : BLOOD_TEXTURES[level.random.nextInt(BLOOD_TEXTURES.length)];
        float radius = drag ? 1.35F : (0.95F + level.random.nextFloat() * 0.9F);
        float yaw = level.random.nextFloat() * Mth.TWO_PI;
        DECALS.add(new GroundDecal(tex, ground, radius, yaw,
                ClientHallucinationState.localTicks(), 540 + level.random.nextInt(320), 0.78F));
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        checkClear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused() || mc.level == null || mc.player == null || !mc.player.isAlive()) return;
        if (!ClientHallucinationState.groundDecalsAllowed()) {
            if (!DECALS.isEmpty()) DECALS.clear();
            if (!TRAIL.isEmpty()) TRAIL.clear();
            return;
        }

        LocalPlayer player = mc.player;
        long now = ClientHallucinationState.localTicks();
        float severity = ClientHallucinationState.effectiveSeverity();
        int tier = ClientHallucinationState.activeTier();

        // Expire old or distant decals
        Iterator<GroundDecal> it = DECALS.iterator();
        while (it.hasNext()) {
            GroundDecal d = it.next();
            if (now - d.bornTick >= d.maxAge || d.center.distanceToSqr(player.position()) > 34.0 * 34.0) {
                it.remove();
            }
        }

        // Record trail points while walking on ground
        if (player.onGround() && player.position().distanceToSqr(lastTrailPos) >= 1.15 * 1.15) {
            Vec3 delta = player.position().subtract(lastTrailPos);
            float moveYaw = (float) Mth.atan2(delta.z, delta.x);
            lastTrailPos = player.position();
            TRAIL.addLast(new TrailPoint(lastTrailPos, moveYaw));
            while (TRAIL.size() > 14) TRAIL.removeFirst();
        }

        // Spawn blood stains strictly BEHIND the player's gaze
        if (stainCooldown > 0) {
            stainCooldown--;
        } else {
            spawnRearBloodStain(mc.level, player, now, severity);
            int base = (int) Mth.clamp(210 / Math.max(0.35F, severity), 65, 280);
            stainCooldown = base + mc.level.random.nextInt(90);
        }

        // Spawn reverse bloody footprints along recent trail behind player (tier >= 2)
        if (tier >= 2) {
            if (footprintCooldown > 0) {
                footprintCooldown--;
            } else if (TRAIL.size() >= 3) {
                spawnReverseFootprint(mc.level, player, now);
                int base = (int) Mth.clamp(52 / Math.max(0.45F, severity), 16, 75);
                footprintCooldown = base + mc.level.random.nextInt(20);
            }
        }
    }

    private static void spawnRearBloodStain(Level level, LocalPlayer player, long now, float severity) {
        Vec3 forward = Vec3.directionFromRotation(0.0F, player.getYRot());
        // Pick a spot behind the player (125..235 degrees from facing)
        double backAngle = Math.PI + (level.random.nextDouble() - 0.5) * 1.65;
        double dist = 3.2 + level.random.nextDouble() * 5.8;
        Vec3 candidate = player.position().add(forward.yRot((float) backAngle).scale(dist));
        Vec3 ground = snapToGround(level, candidate);
        if (ground == null) return;

        // Verify it's actually outside the player's forward sight cone
        Vec3 toSpot = ground.subtract(player.getEyePosition()).normalize();
        if (toSpot.dot(player.getLookAngle()) > 0.15) return;

        if (DECALS.size() >= MAX_DECALS) DECALS.remove(0);
        boolean drag = severity >= 0.6F && level.random.nextFloat() < 0.40F;
        ResourceLocation tex = drag ? BLOOD_TEXTURES[4] : BLOOD_TEXTURES[level.random.nextInt(4)];
        float radius = drag ? (1.15F + level.random.nextFloat() * 0.55F) : (0.75F + level.random.nextFloat() * 0.85F);
        float alpha = Mth.clamp(0.45F + severity * 0.35F, 0.42F, 0.85F);
        DECALS.add(new GroundDecal(tex, ground, radius, level.random.nextFloat() * Mth.TWO_PI,
                now, 480 + level.random.nextInt(260), alpha));
    }

    private static void spawnReverseFootprint(Level level, LocalPlayer player, long now) {
        // Choose an older trail point 3..7 steps behind the player
        int skip = Math.min(TRAIL.size() - 1, 2 + level.random.nextInt(Math.min(5, TRAIL.size() - 1)));
        TrailPoint chosen = null;
        int idx = TRAIL.size() - 1;
        for (TrailPoint tp : TRAIL) {
            if (idx == skip) {
                chosen = tp;
                break;
            }
            idx--;
        }
        if (chosen == null) return;
        if (chosen.pos.distanceToSqr(player.position()) < 2.2 * 2.2) return;
        Vec3 toSpot = chosen.pos.subtract(player.getEyePosition()).normalize();
        if (toSpot.dot(player.getLookAngle()) > 0.25) return;

        // Lateral left/right stride offset, rotated so toes face directly toward the player (backward!)
        float sideSign = nextFootLeft ? -1.0F : 1.0F;
        nextFootLeft = !nextFootLeft;
        double perpX = -Math.sin(chosen.yawRad) * 0.18 * sideSign;
        double perpZ = Math.cos(chosen.yawRad) * 0.18 * sideSign;
        Vec3 ground = snapToGround(level, chosen.pos.add(perpX, 0, perpZ));
        if (ground == null) return;

        if (DECALS.size() >= MAX_DECALS) DECALS.remove(0);
        // Toes point toward player's travel direction (facing your back as if someone walked backward)
        float reverseYaw = chosen.yawRad + Mth.HALF_PI;
        ResourceLocation tex = (sideSign < 0) ? FOOTPRINT_LEFT : FOOTPRINT_RIGHT;
        DECALS.add(new GroundDecal(tex, ground, 0.34F, reverseYaw, now, 420 + level.random.nextInt(180), 0.86F));
    }

    private static Vec3 snapToGround(Level level, Vec3 at) {
        Vec3 top = new Vec3(at.x, at.y + 2.5, at.z);
        Vec3 bot = new Vec3(at.x, at.y - 4.5, at.z);
        var hit = level.clip(new ClipContext(top, bot, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        return new Vec3(hit.getLocation().x, hit.getLocation().y + 0.022, hit.getLocation().z);
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        checkClear();
        if (DECALS.isEmpty() || !ClientHallucinationState.groundDecalsAllowed()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        Camera cam = event.getCamera();
        Vec3 camPos = cam.getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        long now = ClientHallucinationState.localTicks();
        float pt = event.getPartialTick();

        for (GroundDecal d : DECALS) {
            float age = (now - d.bornTick) + pt;
            float fadeIn = Mth.clamp(age / 12.0F, 0.0F, 1.0F);
            float fadeOut = Mth.clamp((d.maxAge - age) / 60.0F, 0.0F, 1.0F);
            float alpha = fadeIn * fadeOut * d.maxAlpha;
            if (alpha <= 0.015F) continue;

            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(d.center));
            VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(d.texture));

            double cx = d.center.x - camPos.x;
            double cy = d.center.y - camPos.y;
            double cz = d.center.z - camPos.z;
            float cos = Mth.cos(d.yawRad) * d.radius;
            float sin = Mth.sin(d.yawRad) * d.radius;

            // Four rotated corners lying flat on the surface
            double x0 = cx + (-cos + sin), z0 = cz + (-sin - cos);
            double x1 = cx + (-cos - sin), z1 = cz + (-sin + cos);
            double x2 = cx + (cos - sin), z2 = cz + (sin + cos);
            double x3 = cx + (cos + sin), z3 = cz + (sin - cos);

            pose.pushPose();
            Matrix4f mat = pose.last().pose();
            vertex(vc, mat, x0, cy, z0, 0, 0, alpha, light);
            vertex(vc, mat, x1, cy, z1, 0, 1, alpha, light);
            vertex(vc, mat, x2, cy, z2, 1, 1, alpha, light);
            vertex(vc, mat, x3, cy, z3, 1, 0, alpha, light);
            pose.popPose();
        }
        buffers.endBatch();
    }

    private static void vertex(VertexConsumer vc, Matrix4f mat, double x, double y, double z,
                               float u, float v, float alpha, int light) {
        vc.vertex(mat, (float) x, (float) y, (float) z)
                .color(1.0F, 1.0F, 1.0F, alpha)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(0.0F, 1.0F, 0.0F)
                .endVertex();
    }

    private HallucinationDecalRenderer() {}
}
