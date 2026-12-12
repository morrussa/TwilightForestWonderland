package dev.twilightwonderland.client.item;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.revolver.Cartridge;
import dev.twilightwonderland.combat.revolver.menu.GunAttachmentNetwork.VisualRay;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * TACZ-inspired client ballistic presentation:
 * - High-velocity 3D additive bullet tracer beams with first-person muzzle parallax convergence and distance width scaling.
 * - Surface-aligned large-caliber bullet hole decals that glow ember-hot for 1.4s before cooling to charred black.
 * - Normal-cone velocity-stretched ricochet spark streaks and restrained block material splinters + block step sound.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class RevolverBallisticsRenderer {
    private static final ResourceLocation TRACER_TEX = ResourceLocation.fromNamespaceAndPath(
            TwilightWonderland.MOD_ID, "textures/effects/revolver_tracer.png");
    private static final ResourceLocation BULLET_HOLE_TEX = ResourceLocation.fromNamespaceAndPath(
            TwilightWonderland.MOD_ID, "textures/effects/revolver_bullet_hole.png");

    private static final int MAX_TRACERS = 48;
    private static final int MAX_HOLES = 96;
    private static final int MAX_SPARKS = 160;
    private static final int HOLE_LIFETIME_TICKS = 240;
    private static final float HOLE_COOL_TICKS = 28.0F;

    private static final List<Tracer> TRACERS = new ArrayList<>();
    private static final List<BulletHole> HOLES = new ArrayList<>();
    private static final List<Spark> SPARKS = new ArrayList<>();
    private static ClientLevel currentLevel;
    private static long lastStepSoundTick = -1;

    public static void onShot(int shooterId, boolean rightArm, Cartridge cartridge, Vec3 serverMuzzle, List<VisualRay> rays) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || rays.isEmpty()) return;
        syncLevel(level);
        RandomSource random = level.random;

        boolean localFirstPerson = mc.player != null && mc.player.getId() == shooterId
                && mc.options.getCameraType().isFirstPerson();
        Vec3 startOrigin = serverMuzzle;
        if (localFirstPerson) {
            var cam = mc.gameRenderer.getMainCamera();
            Vector3f look = cam.getLookVector();
            Vector3f left = cam.getLeftVector();
            Vector3f up = cam.getUpVector();
            float side = rightArm ? -0.22F : 0.22F; // Camera.getLeftVector points left, so negative is right.
            startOrigin = cam.getPosition().add(
                    look.x() * 0.72 + left.x() * side - up.x() * 0.14,
                    look.y() * 0.72 + left.y() * side - up.y() * 0.14,
                    look.z() * 0.72 + left.z() * side - up.z() * 0.14);
        }

        int color = switch (cartridge) {
            case TRACER -> 0xFFD966;
            case BRINE -> 0x7FE8FF;
            case SCATTER -> 0xFFB86B;
            case BLANK -> 0xFFE2B0;
            case STANDARD -> 0xFFEDD0;
        };
        float baseWidth = switch (cartridge) {
            case TRACER -> 0.022F;
            case BRINE -> 0.019F;
            case SCATTER -> 0.012F;
            case STANDARD -> 0.015F;
            case BLANK -> 0.010F;
        };
        float speedBlocksPerTick = switch (cartridge) {
            case TRACER -> 7.5F;
            case BRINE -> 12.0F;
            case SCATTER -> 9.0F;
            default -> 10.5F;
        };

        boolean playedStep = false;
        for (VisualRay ray : rays) {
            Vec3 end = ray.end();
            double totalDist = startOrigin.distanceTo(end);
            if (totalDist > 1.2D && cartridge != Cartridge.BLANK) {
                // Keep short-range shots visible for ~2.5 ticks so the supersonic streak clearly zips across the view.
                float flightTicks = Mth.clamp((float) (totalDist / speedBlocksPerTick), 2.2F, 6.5F);
                float streakLen = (float) Mth.clamp(totalDist * 0.48D, 1.8D, cartridge == Cartridge.TRACER ? 9.5D : 6.2D);
                if (TRACERS.size() >= MAX_TRACERS) TRACERS.remove(0);
                TRACERS.add(new Tracer(startOrigin, end, flightTicks, streakLen, baseWidth, color, localFirstPerson));
            }

            if (ray.hitBlock() != null && ray.hitFace() != null) {
                spawnBlockHit(mc, level, random, ray.hitBlock(), ray.hitFace(), end, cartridge, !playedStep);
                playedStep = true;
            } else if (ray.hitEntity()) {
                spawnEntitySparks(random, end, startOrigin.subtract(end).normalize(), cartridge);
            }
        }
    }

    private static void spawnBlockHit(Minecraft mc, ClientLevel level, RandomSource random,
                                      BlockPos pos, Direction face, Vec3 hitPos, Cartridge cartridge, boolean allowStepSound) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return;

        // 1. Surface-aligned large-caliber scorched bullet hole decal (glows hot -> cools black).
        if (HOLES.size() >= MAX_HOLES) HOLES.remove(0);
        float size = cartridge == Cartridge.SCATTER ? 0.048F : 0.072F;
        float normalBias = 0.006F + random.nextFloat() * 0.005F;
        float roll = random.nextFloat() * Mth.TWO_PI;
        int emberColor = cartridge == Cartridge.TRACER ? 0xFFCC44
                : (cartridge == Cartridge.BRINE ? 0x6EE6FF : 0xFF7B2E);
        HOLES.add(new BulletHole(pos.immutable(), face, hitPos, size, normalBias, roll,
                HOLE_LIFETIME_TICKS + random.nextInt(60), emberColor));

        // 2. Material-aware block step sound (TACZ HitBlockEffectHandler pattern, throttled 1/tick).
        if (allowStepSound && level.getGameTime() != lastStepSoundTick) {
            lastStepSoundTick = level.getGameTime();
            SoundType st = state.getSoundType();
            SoundEvent step = st.getStepSound();
            level.playLocalSound(hitPos.x, hitPos.y, hitPos.z, step, SoundSource.BLOCKS,
                    st.getVolume() * 0.65F, st.getPitch() * (0.9F + random.nextFloat() * 0.2F), false);
        }

        // 3. Normal-cone high-velocity ricochet spark streaks (custom 3D lines, not blocky vanilla flames).
        Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
        int sparkCount = cartridge == Cartridge.SCATTER ? 3 : 7;
        for (int i = 0; i < sparkCount; i++) {
            Vec3 dir = coneDirection(random, normal, 38.0F);
            double spd = 0.22D + random.nextDouble() * 0.34D;
            int sparkColor = cartridge == Cartridge.TRACER ? 0xFFE070
                    : (cartridge == Cartridge.BRINE ? 0x99F2FF : 0xFFAA44);
            addSpark(hitPos.add(normal.scale(0.025D)), dir.scale(spd), 4 + random.nextInt(5), sparkColor);
        }

        // 4. Restrained TACZ-style normal-cone block chips (3-4 tight splinters launched along the surface normal).
        int chips = cartridge == Cartridge.SCATTER ? 2 : 4;
        var opt = new BlockParticleOption(ParticleTypes.BLOCK, state);
        for (int i = 0; i < chips; i++) {
            Vec3 dir = coneDirection(random, normal, 30.0F);
            double spd = 0.14D + random.nextDouble() * 0.08D;
            Vec3 p = hitPos.add(normal.scale(0.03D));
            mc.particleEngine.createParticle(opt, p.x, p.y, p.z, dir.x * spd, dir.y * spd + 0.04D, dir.z * spd);
        }
    }

    private static void spawnEntitySparks(RandomSource random, Vec3 hitPos, Vec3 backNormal, Cartridge cartridge) {
        int count = cartridge == Cartridge.SCATTER ? 3 : 6;
        int entitySparkColor = cartridge == Cartridge.BRINE ? 0x99F2FF : 0xFFD280;
        for (int i = 0; i < count; i++) {
            Vec3 dir = coneDirection(random, backNormal, 48.0F);
            double spd = 0.18D + random.nextDouble() * 0.28D;
            addSpark(hitPos, dir.scale(spd), 4 + random.nextInt(4), entitySparkColor);
        }
    }

    private static void addSpark(Vec3 pos, Vec3 vel, int life, int color) {
        if (SPARKS.size() >= MAX_SPARKS) SPARKS.remove(0);
        SPARKS.add(new Spark(pos, vel, life, color));
    }

    private static Vec3 coneDirection(RandomSource random, Vec3 normal, float maxAngleDeg) {
        Vec3 axis = normal.normalize();
        Vec3 ref = Math.abs(axis.y) < 0.9D ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 tangent = axis.cross(ref).normalize();
        Vec3 bitangent = axis.cross(tangent).normalize();
        double maxRad = Math.toRadians(maxAngleDeg);
        double theta = random.nextDouble() * Mth.TWO_PI;
        double cosMin = Math.cos(maxRad);
        double cosPhi = cosMin + random.nextDouble() * (1.0D - cosMin);
        double sinPhi = Math.sqrt(Math.max(0.0D, 1.0D - cosPhi * cosPhi));
        return axis.scale(cosPhi)
                .add(tangent.scale(Math.cos(theta) * sinPhi))
                .add(bitangent.scale(Math.sin(theta) * sinPhi))
                .normalize();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            clear();
            return;
        }
        syncLevel(level);
        if (mc.isPaused()) return;

        for (Iterator<Tracer> it = TRACERS.iterator(); it.hasNext(); ) {
            Tracer t = it.next();
            if (++t.age > t.flightTicks + 1.5F) it.remove();
        }
        for (Iterator<BulletHole> it = HOLES.iterator(); it.hasNext(); ) {
            BulletHole h = it.next();
            h.age++;
            if (h.age >= h.lifetime || level.getBlockState(h.blockPos).isAir()) it.remove();
        }
        for (Iterator<Spark> it = SPARKS.iterator(); it.hasNext(); ) {
            Spark s = it.next();
            s.prevPos = s.pos;
            s.pos = s.pos.add(s.vel);
            s.vel = new Vec3(s.vel.x * 0.84D, s.vel.y * 0.84D - 0.032D, s.vel.z * 0.84D);
            if (++s.age >= s.lifetime) it.remove();
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (TRACERS.isEmpty() && HOLES.isEmpty() && SPARKS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;

        Vec3 camPos = event.getCamera().getPosition();
        float partialTick = event.getPartialTick();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        pose.pushPose();
        pose.translate(-camPos.x, -camPos.y, -camPos.z);
        Matrix4f mat = pose.last().pose();
        Matrix3f norm = pose.last().normal();

        // 1. Surface-aligned bullet holes (glowing hot -> cooling charred black)
        if (!HOLES.isEmpty()) {
            VertexConsumer holeBuf = buffers.getBuffer(RenderType.entityTranslucent(BULLET_HOLE_TEX));
            for (BulletHole hole : HOLES) {
                renderBulletHole(holeBuf, mat, norm, level, hole, partialTick);
            }
            buffers.endBatch(RenderType.entityTranslucent(BULLET_HOLE_TEX));
        }

        // 2. Additive 3D supersonic bullet tracers & normal-cone velocity-stretched sparks
        if (!TRACERS.isEmpty() || !SPARKS.isEmpty()) {
            VertexConsumer beamBuf = buffers.getBuffer(RenderType.eyes(TRACER_TEX));
            for (Tracer tracer : TRACERS) {
                renderTracer(beamBuf, mat, norm, camPos, tracer, partialTick);
            }
            for (Spark spark : SPARKS) {
                renderSpark(beamBuf, mat, norm, camPos, spark, partialTick);
            }
            buffers.endBatch(RenderType.eyes(TRACER_TEX));
        }

        pose.popPose();
    }

    private static void renderTracer(VertexConsumer buf, Matrix4f mat, Matrix3f norm, Vec3 camPos,
                                     Tracer tracer, float partialTick) {
        float age = tracer.age + partialTick;
        float progress = age / tracer.flightTicks;
        if (progress > 1.35F) return;

        Vec3 delta = tracer.end.subtract(tracer.start);
        double totalLen = delta.length();
        if (totalLen < 0.1D) return;
        Vec3 dir = delta.scale(1.0D / totalLen);

        double headDist = Math.min(totalLen, progress * totalLen);
        double tailDist = Math.max(tracer.localFirstPerson ? 1.55D : 0.0D, headDist - tracer.streakLength);
        if (headDist <= tailDist + 0.05D) return;

        Vec3 tail = tracer.start.add(dir.scale(tailDist));
        Vec3 head = tracer.start.add(dir.scale(headDist));

        // Distance-compensated thin width (TACZ EntityBulletRenderer pattern)
        double midDist = tail.lerp(head, 0.5D).distanceTo(camPos);
        float halfW = tracer.baseWidth * (float) Math.max(1.0D, midDist / 3.5D);
        float fade = progress <= 1.0F ? 1.0F : Mth.clamp(1.0F - (progress - 1.0F) / 0.35F, 0.0F, 1.0F);
        int r = Mth.clamp(Math.round(((tracer.color >> 16) & 255) * fade), 0, 255);
        int g = Mth.clamp(Math.round(((tracer.color >> 8) & 255) * fade), 0, 255);
        int b = Mth.clamp(Math.round((tracer.color & 255) * fade), 0, 255);

        drawCrossedBeam(buf, mat, norm, tail, head, dir, halfW, r, g, b);
    }

    private static void renderSpark(VertexConsumer buf, Matrix4f mat, Matrix3f norm, Vec3 camPos,
                                    Spark spark, float partialTick) {
        Vec3 head = spark.prevPos.lerp(spark.pos, partialTick);
        Vec3 velDir = spark.vel;
        double speed = velDir.length();
        if (speed < 1e-4D) return;
        Vec3 dir = velDir.scale(1.0D / speed);
        Vec3 tail = head.subtract(dir.scale(Math.min(0.45D, speed * 1.45D)));

        float remain = Mth.clamp(1.0F - (spark.age + partialTick) / spark.lifetime, 0.0F, 1.0F);
        float halfW = 0.009F * (float) Math.max(1.0D, head.distanceTo(camPos) / 5.0D) * (0.5F + 0.5F * remain);
        int r = Mth.clamp(Math.round(((spark.color >> 16) & 255) * remain), 0, 255);
        int g = Mth.clamp(Math.round(((spark.color >> 8) & 255) * remain), 0, 255);
        int b = Mth.clamp(Math.round((spark.color & 255) * remain), 0, 255);

        drawCrossedBeam(buf, mat, norm, tail, head, dir, halfW, r, g, b);
    }

    private static void drawCrossedBeam(VertexConsumer buf, Matrix4f mat, Matrix3f norm,
                                        Vec3 tail, Vec3 head, Vec3 dir, float halfW, int r, int g, int b) {
        Vec3 ref = Math.abs(dir.y) < 0.92D ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 side1 = dir.cross(ref).normalize().scale(halfW);
        Vec3 side2 = dir.cross(side1).normalize().scale(halfW);
        drawDoubleQuad(buf, mat, norm, tail, head, side1, r, g, b);
        drawDoubleQuad(buf, mat, norm, tail, head, side2, r, g, b);
    }

    private static void drawDoubleQuad(VertexConsumer buf, Matrix4f mat, Matrix3f norm,
                                       Vec3 tail, Vec3 head, Vec3 offset, int r, int g, int b) {
        float x0 = (float) (tail.x - offset.x), y0 = (float) (tail.y - offset.y), z0 = (float) (tail.z - offset.z);
        float x1 = (float) (tail.x + offset.x), y1 = (float) (tail.y + offset.y), z1 = (float) (tail.z + offset.z);
        float x2 = (float) (head.x + offset.x), y2 = (float) (head.y + offset.y), z2 = (float) (head.z + offset.z);
        float x3 = (float) (head.x - offset.x), y3 = (float) (head.y - offset.y), z3 = (float) (head.z - offset.z);

        // Front & back winding so additive RenderType.eyes never culls from any angle
        v(buf, mat, norm, x0, y0, z0, 0.0F, 0.0F, r, g, b, 255, LightTexture.FULL_BRIGHT, 0, 1, 0);
        v(buf, mat, norm, x1, y1, z1, 0.0F, 1.0F, r, g, b, 255, LightTexture.FULL_BRIGHT, 0, 1, 0);
        v(buf, mat, norm, x2, y2, z2, 1.0F, 1.0F, r, g, b, 255, LightTexture.FULL_BRIGHT, 0, 1, 0);
        v(buf, mat, norm, x3, y3, z3, 1.0F, 0.0F, r, g, b, 255, LightTexture.FULL_BRIGHT, 0, 1, 0);

        v(buf, mat, norm, x3, y3, z3, 1.0F, 0.0F, r, g, b, 255, LightTexture.FULL_BRIGHT, 0, -1, 0);
        v(buf, mat, norm, x2, y2, z2, 1.0F, 1.0F, r, g, b, 255, LightTexture.FULL_BRIGHT, 0, -1, 0);
        v(buf, mat, norm, x1, y1, z1, 0.0F, 1.0F, r, g, b, 255, LightTexture.FULL_BRIGHT, 0, -1, 0);
        v(buf, mat, norm, x0, y0, z0, 0.0F, 0.0F, r, g, b, 255, LightTexture.FULL_BRIGHT, 0, -1, 0);
    }

    private static void renderBulletHole(VertexConsumer buf, Matrix4f mat, Matrix3f norm, ClientLevel level,
                                         BulletHole hole, float partialTick) {
        float age = hole.age + partialTick;
        // TACZ cooling curve: 0..28 ticks glows fiery hot -> cools to charred black crater.
        float heat = Mth.clamp(1.0F - age / HOLE_COOL_TICKS, 0.0F, 1.0F);
        float heatSq = heat * heat;

        int worldLight = LevelRenderer.getLightColor(level, hole.blockPos.relative(hole.face));
        int blockL = Math.round(Mth.lerp(heat, LightTexture.block(worldLight), 15.0F));
        int skyL = Math.round(Mth.lerp(heat, LightTexture.sky(worldLight), 15.0F));
        int light = LightTexture.pack(blockL, skyL);

        int emberR = (hole.emberColor >> 16) & 255;
        int emberG = (hole.emberColor >> 8) & 255;
        int emberB = hole.emberColor & 255;
        int r = Math.round(Mth.lerp(heatSq, 26.0F, emberR));
        int g = Math.round(Mth.lerp(heatSq, 22.0F, emberG));
        int b = Math.round(Mth.lerp(heatSq, 22.0F, emberB));

        float fadeStart = hole.lifetime * 0.80F;
        float fade = age < fadeStart ? 1.0F : Mth.clamp(1.0F - (age - fadeStart) / (hole.lifetime - fadeStart), 0.0F, 1.0F);
        int a = Math.round(235.0F * fade);
        if (a <= 2) return;

        Quaternionf rot = hole.face.getRotation();
        rot.rotateY(hole.roll);
        Vector3f step = hole.face.step();
        float cx = (float) hole.pos.x + step.x() * hole.normalBias;
        float cy = (float) hole.pos.y + step.y() * hole.normalBias;
        float cz = (float) hole.pos.z + step.z() * hole.normalBias;
        float s = hole.size;

        Vector3f[] pts = {
                new Vector3f(-s, 0.0F, -s),
                new Vector3f(-s, 0.0F, s),
                new Vector3f(s, 0.0F, s),
                new Vector3f(s, 0.0F, -s)
        };
        for (Vector3f p : pts) {
            p.rotate(rot);
            p.add(cx, cy, cz);
        }
        v(buf, mat, norm, pts[0].x(), pts[0].y(), pts[0].z(), 0.0F, 0.0F, r, g, b, a, light, step.x(), step.y(), step.z());
        v(buf, mat, norm, pts[1].x(), pts[1].y(), pts[1].z(), 0.0F, 1.0F, r, g, b, a, light, step.x(), step.y(), step.z());
        v(buf, mat, norm, pts[2].x(), pts[2].y(), pts[2].z(), 1.0F, 1.0F, r, g, b, a, light, step.x(), step.y(), step.z());
        v(buf, mat, norm, pts[3].x(), pts[3].y(), pts[3].z(), 1.0F, 0.0F, r, g, b, a, light, step.x(), step.y(), step.z());
    }

    private static void v(VertexConsumer buf, Matrix4f mat, Matrix3f norm,
                          float x, float y, float z, float u, float v,
                          int r, int g, int b, int a, int light, float nx, float ny, float nz) {
        buf.vertex(mat, x, y, z)
                .color(r, g, b, a)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(norm, nx, ny, nz)
                .endVertex();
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
        TRACERS.clear();
        HOLES.clear();
        SPARKS.clear();
        currentLevel = null;
        lastStepSoundTick = -1;
    }

    private static final class Tracer {
        final Vec3 start, end;
        final float flightTicks, streakLength, baseWidth;
        final int color;
        final boolean localFirstPerson;
        int age;

        Tracer(Vec3 start, Vec3 end, float flightTicks, float streakLength, float baseWidth, int color, boolean localFirstPerson) {
            this.start = start;
            this.end = end;
            this.flightTicks = flightTicks;
            this.streakLength = streakLength;
            this.baseWidth = baseWidth;
            this.color = color;
            this.localFirstPerson = localFirstPerson;
        }
    }

    private static final class BulletHole {
        final BlockPos blockPos;
        final Direction face;
        final Vec3 pos;
        final float size, normalBias, roll;
        final int lifetime, emberColor;
        int age;

        BulletHole(BlockPos blockPos, Direction face, Vec3 pos, float size, float normalBias, float roll, int lifetime, int emberColor) {
            this.blockPos = blockPos;
            this.face = face;
            this.pos = pos;
            this.size = size;
            this.normalBias = normalBias;
            this.roll = roll;
            this.lifetime = lifetime;
            this.emberColor = emberColor;
        }
    }

    private static final class Spark {
        Vec3 prevPos, pos, vel;
        final int lifetime, color;
        int age;

        Spark(Vec3 pos, Vec3 vel, int lifetime, int color) {
            this.prevPos = pos;
            this.pos = pos;
            this.vel = vel;
            this.lifetime = lifetime;
            this.color = color;
        }
    }

    private RevolverBallisticsRenderer() {}
}
