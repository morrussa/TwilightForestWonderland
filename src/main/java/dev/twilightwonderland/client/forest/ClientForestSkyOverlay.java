package dev.twilightwonderland.client.forest;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.client.hallucination.ClientHallucinationState;
import dev.twilightwonderland.config.WonderlandClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * Renders Wonderland's 00:00 twilight sky signature in two selectable styles via
 * {@link WonderlandClientConfig#MAGIC_FOREST_SKY_CLOCK_STYLE}:
 *
 * <ul>
 *   <li><b>{@link WonderlandClientConfig.SkyClockStyle#ECLIPSE_DIAL} (Option A)</b>:
 *       A pixel-art Twilight Eclipse Astrolabe Moon. At Watch Tier 0 and High SEN it reads like a
 *       serene, pale twilight moon with a whisper-faint bezel; as the player's Watch Inversion Tier
 *       climbs or SEN falls, the lunar veil peels away to expose an antique Victorian brass dial,
 *       crisp Roman numerals, hairline fractures, and twin hands mechanically jammed at 23:58.</li>
 *   <li><b>{@link WonderlandClientConfig.SkyClockStyle#STAR_CONSTELLATION} (Option B)</b>:
 *       An ultra-restrained twelve-star constellation dial woven directly into Twilight Forest's
 *       starry sky, with faint broken star-chart arcs and delicate starlight hands emerging at
 *       Low SEN or higher Watch Tiers.</li>
 * </ul>
 *
 * <p>Strictly isolated to {@link WonderlandLevels#KEY}, saves/restores GL state cleanly, and fades
 * smoothly underground and beneath Dark Forest canopies.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class ClientForestSkyOverlay {
    private static final ResourceLocation TEX_MOON_VEIL =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/environment/eclipse_moon_veil.png");
    private static final ResourceLocation TEX_DIAL_FACE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/environment/eclipse_dial_face.png");
    private static final ResourceLocation TEX_DIAL_FRACTURE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/environment/eclipse_dial_fracture.png");
    private static final ResourceLocation TEX_HAND_HOUR =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/environment/eclipse_hand_hour.png");
    private static final ResourceLocation TEX_HAND_MINUTE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/environment/eclipse_hand_minute.png");
    private static final ResourceLocation TEX_STAR_GLINT =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/environment/star_glint.png");

    // Celestial anchor in the northern twilight sky (~44 deg elevation)
    private static final float ELEV_RAD = (float) Math.toRadians(44.0D);
    private static final float SIN_E = Mth.sin(ELEV_RAD);
    private static final float COS_E = Mth.cos(ELEV_RAD);
    private static final float DISTANCE = 92.0F;
    private static final Vector3f SKY_CENTER = new Vector3f(0.0F, DISTANCE * SIN_E, -DISTANCE * COS_E);
    private static final Vector3f BASIS_U = new Vector3f(1.0F, 0.0F, 0.0F);
    private static final Vector3f BASIS_V = new Vector3f(0.0F, COS_E, SIN_E);

    // Optional preview overrides used exclusively by the isolated magicForestVisualTest fixture
    @Nullable
    private static volatile WonderlandClientConfig.SkyClockStyle previewStyleOverride = null;
    private static volatile int previewTierOverride = -1;

    public static void setPreviewOverride(@Nullable WonderlandClientConfig.SkyClockStyle style, int tier) {
        previewStyleOverride = style;
        previewTierOverride = tier;
    }

    public static void clearPreviewOverride() {
        previewStyleOverride = null;
        previewTierOverride = -1;
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        if (!WonderlandClientConfig.magicForestSkyShimmerEnabled()) return;

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null || !WonderlandLevels.isWonderland(level)) return;
        if (event.getCamera().getFluidInCamera() != FogType.NONE) return;

        Vec3 camPos = event.getCamera().getPosition();
        BlockPos camBlock = BlockPos.containing(camPos);
        float outdoor = ClientForestAtmosphere.computeOutdoorFactor(level, camBlock, camPos.y);
        if (outdoor <= 0.10F) return;

        ForestAtmospherePalette.Theme theme = ClientForestAtmosphere.sampleTheme(level, camBlock);
        float visibility = Mth.clamp(theme.profile().auroraStrength() * outdoor, 0.0F, 1.0F);
        if (visibility <= 0.02F) return;

        float sen = ClientForestAtmosphere.currentSenFactor();
        int tier = previewTierOverride >= 0 ? previewTierOverride : ClientHallucinationState.rawTier();
        float timeSeconds = (level.getGameTime() + event.getPartialTick()) * 0.05F;
        WonderlandClientConfig.SkyClockStyle style = previewStyleOverride != null
                ? previewStyleOverride
                : WonderlandClientConfig.magicForestSkyClockStyle();

        float prevFogStart = RenderSystem.getShaderFogStart();
        float prevFogEnd = RenderSystem.getShaderFogEnd();
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        RenderSystem.enableBlend();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        RenderSystem.setShaderFogEnd(Float.MAX_VALUE);

        try {
            Matrix4f mat = poseStack.last().pose();
            if (style == WonderlandClientConfig.SkyClockStyle.STAR_CONSTELLATION) {
                renderStarConstellation(mat, visibility, sen, tier, timeSeconds);
            } else {
                renderEclipseDial(mat, visibility, sen, tier, timeSeconds);
            }
        } finally {
            RenderSystem.setShaderFogStart(prevFogStart);
            RenderSystem.setShaderFogEnd(prevFogEnd);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            poseStack.popPose();
        }
    }

    /**
     * Option A: Pixel-art Twilight Eclipse Astrolabe Moon that peels open from a serene moon
     * (Tier 0 / High SEN) into an antique brass clock dial with 23:58 jammed hands and fractures
     * as Watch Tier climbs or SEN drains.
     */
    private static void renderEclipseDial(Matrix4f mat, float visibility, float sen, int tier, float timeSeconds) {
        float dread = 1.0F - sen;
        float tierNorm = Mth.clamp(tier / 6.0F, 0.0F, 1.0F);
        float reveal = Mth.clamp(Math.max(tierNorm * 0.94F, dread * 0.88F), 0.0F, 1.0F);

        float halfSize = 18.5F;
        float discRadius = halfSize * (32.2F / 48.0F);

        // 1. Dark twilight sky-disc occluder so vanilla stars do not poke through the celestial body
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        float occludeR = Mth.lerp(sen, 0.055F, 0.090F);
        float occludeG = Mth.lerp(sen, 0.058F, 0.082F);
        float occludeB = Mth.lerp(sen, 0.078F, 0.165F);
        drawSkyDisc(mat, discRadius, occludeR, occludeG, occludeB, 0.92F * visibility);

        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);

        // 2. Antique Victorian pixel-art astrolabe face (subtle ghost at Tier 0 High SEN, sharp as it peels open)
        float dialAlpha = Mth.lerp(reveal, 0.24F, 0.94F) * visibility;
        float dialTintR = Mth.lerp(dread, 1.00F, 0.86F);
        float dialTintG = Mth.lerp(dread, 0.97F, 0.88F);
        float dialTintB = Mth.lerp(dread, 0.94F, 0.96F);
        drawTexturedPlane(mat, TEX_DIAL_FACE, halfSize, 0.0F, dialTintR, dialTintG, dialTintB, dialAlpha);

        // 3. Pixel-art lunar veil (luminous twilight moon at Tier 0 High SEN; peels back as reveal rises)
        float veilAlpha = Mth.lerp(reveal, 0.92F, 0.14F) * visibility;
        if (veilAlpha > 0.02F) {
            float veilR = Mth.lerp(dread, 1.00F, 0.82F);
            float veilG = Mth.lerp(dread, 0.98F, 0.85F);
            float veilB = Mth.lerp(dread, 1.00F, 0.92F);
            drawTexturedPlane(mat, TEX_MOON_VEIL, halfSize, 0.0F, veilR, veilG, veilB, veilAlpha);
        }

        // 4. Twin pixel-art hands permanently jammed just before midnight (23:58 -> straining toward 00:00)
        float handsAlpha = Mth.lerp(reveal, 0.22F, 0.96F) * visibility;
        if (handsAlpha > 0.03F) {
            float strain = computeJammedMinuteStrain(timeSeconds, reveal);
            float hourAngle = (float) Math.toRadians(-1.5D + strain * 0.18D);
            float minuteAngle = (float) Math.toRadians(-12.5D + strain);

            drawTexturedPlane(mat, TEX_HAND_HOUR, halfSize, hourAngle, dialTintR, dialTintG, dialTintB, handsAlpha);
            drawTexturedPlane(mat, TEX_HAND_MINUTE, halfSize, minuteAngle, 1.0F, Mth.lerp(dread, 0.98F, 0.90F),
                    Mth.lerp(dread, 0.96F, 0.90F), handsAlpha);
        }

        // 5. Fractures & dried crimson stain pooling around XII at higher reveal / Low SEN
        float fractureAlpha = Mth.clamp((reveal - 0.28F) / 0.65F, 0.0F, 1.0F) * 0.86F * visibility;
        if (fractureAlpha > 0.02F) {
            drawTexturedPlane(mat, TEX_DIAL_FRACTURE, halfSize, 0.0F, 1.0F, 1.0F, 1.0F, fractureAlpha);
        }
    }

    /**
     * Option B: Subtle twelve-star constellation dial woven seamlessly into Twilight Forest's
     * starry zenith. Whisper-faint at High SEN; reveals broken star-chart arcs and 23:58
     * starlight hands as SEN drops or Watch Tier rises.
     */
    private static void renderStarConstellation(Matrix4f mat, float visibility, float sen, int tier, float timeSeconds) {
        float dread = 1.0F - sen;
        float tierNorm = Mth.clamp(tier / 6.0F, 0.0F, 1.0F);
        float reveal = Mth.clamp(Math.max(tierNorm * 0.90F, dread * 0.92F), 0.0F, 1.0F);

        float ringRadius = 21.5F;
        float strain = computeJammedMinuteStrain(timeSeconds, reveal);

        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);

        // 1. Hair-thin, soft-feathered broken star-chart arcs connecting the 12 hour stars
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        float arcAlpha = Mth.lerp(reveal, 0.13F, 0.34F) * visibility;
        float lineR = Mth.lerp(dread, 0.82F, 0.78F);
        float lineG = Mth.lerp(dread, 0.84F, 0.84F);
        float lineB = Mth.lerp(dread, 1.00F, 0.94F);

        for (int h = 0; h < 12; h++) {
            float a0 = h * (Mth.TWO_PI / 12.0F);
            float a1 = (h + 1) * (Mth.TWO_PI / 12.0F);
            // Draw only the middle 54% of each chord, feathered to 0 at both ends
            float x0 = Mth.sin(a0) * ringRadius;
            float y0 = Mth.cos(a0) * ringRadius;
            float x1 = Mth.sin(a1) * ringRadius;
            float y1 = Mth.cos(a1) * ringRadius;

            float sx = Mth.lerp(0.23F, x0, x1);
            float sy = Mth.lerp(0.23F, y0, y1);
            float ex = Mth.lerp(0.77F, x0, x1);
            float ey = Mth.lerp(0.77F, y0, y1);
            drawFeatheredStarLine(mat, sx, sy, ex, ey, 0.16F, lineR, lineG, lineB, arcAlpha);
        }

        // 2. Delicate starlight hands poised at 23:58 (very faint at High SEN, unmistakable at Low SEN / high tier)
        float handLineAlpha = Mth.lerp(reveal, 0.16F, 0.56F) * visibility;
        float hourAng = (float) Math.toRadians(-1.5D + strain * 0.18D);
        float minAng = (float) Math.toRadians(-12.5D + strain);

        // Hour star-ray
        float hx = Mth.sin(hourAng) * (ringRadius * 0.56F);
        float hy = Mth.cos(hourAng) * (ringRadius * 0.56F);
        drawFeatheredStarLine(mat, 0.0F, 0.0F, hx, hy, 0.24F,
                Mth.lerp(dread, 0.98F, 0.84F), Mth.lerp(dread, 0.88F, 0.86F), Mth.lerp(dread, 0.66F, 0.92F),
                handLineAlpha * 0.90F);

        // Minute star-ray (shifts toward pale crimson-ember at Low SEN)
        float mx = Mth.sin(minAng) * (ringRadius * 0.88F);
        float my = Mth.cos(minAng) * (ringRadius * 0.88F);
        float minR = Mth.lerp(dread, 0.98F, 0.96F);
        float minG = Mth.lerp(dread, 0.84F, 0.34F);
        float minB = Mth.lerp(dread, 0.72F, 0.40F);
        drawFeatheredStarLine(mat, 0.0F, 0.0F, mx, my, 0.22F, minR, minG, minB, handLineAlpha);

        // 3. Pixel-art 4-point constellation stars at the 12 hours, Polaris pivot, and XII triad
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, TEX_STAR_GLINT);

        // Central Polaris pivot star
        float pivotTwinkle = 0.82F + 0.18F * Mth.sin(timeSeconds * 1.4F);
        drawStarSprite(mat, 0.0F, 0.0F, 1.65F,
                Mth.lerp(dread, 1.00F, 0.88F), Mth.lerp(dread, 0.94F, 0.92F), Mth.lerp(dread, 0.78F, 1.00F),
                0.85F * visibility * pivotTwinkle);

        for (int h = 0; h < 12; h++) {
            float ang = h * (Mth.TWO_PI / 12.0F);
            float sx = Mth.sin(ang) * ringRadius;
            float sy = Mth.cos(ang) * ringRadius;
            boolean isZero = (h == 0);
            boolean isCardinal = (h % 3 == 0);
            float twinkle = 0.78F + 0.22F * Mth.sin(timeSeconds * (1.2F + (h % 4) * 0.35F) + h * 1.7F);

            float size = isZero ? 2.45F : (isCardinal ? 1.85F : 1.25F);
            float alpha = (isZero ? 0.96F : (isCardinal ? 0.82F : 0.62F)) * visibility * twinkle;

            float sr, sg, sb;
            if (isZero) {
                sr = Mth.lerp(dread, 1.00F, 0.98F);
                sg = Mth.lerp(dread, 0.88F, 0.30F);
                sb = Mth.lerp(dread, 0.62F, 0.36F);
            } else if (isCardinal) {
                sr = Mth.lerp(dread, 0.98F, 0.84F);
                sg = Mth.lerp(dread, 0.92F, 0.88F);
                sb = Mth.lerp(dread, 0.78F, 1.00F);
            } else {
                sr = 0.86F;
                sg = 0.88F;
                sb = 1.00F;
            }
            drawStarSprite(mat, sx, sy, size, sr, sg, sb, alpha);

            // Twin escort micro-stars framing XII (00:00) so the midnight crown reads effortlessly
            if (isZero) {
                float escortAlpha = 0.72F * visibility * twinkle;
                drawStarSprite(mat, sx - 2.4F, sy - 0.3F, 1.05F, sr, sg, sb, escortAlpha);
                drawStarSprite(mat, sx + 2.4F, sy - 0.3F, 1.05F, sr, sg, sb, escortAlpha);
            }
        }

        // Tiny guide star at the tip of the minute ray so the 23:58 pointer feels stitched from starlight
        float tipTwinkle = 0.80F + 0.20F * Mth.sin(timeSeconds * 3.2F);
        drawStarSprite(mat, mx, my, 1.25F, minR, minG, minB, Mth.lerp(reveal, 0.40F, 0.90F) * visibility * tipTwinkle);
        drawStarSprite(mat, hx, hy, 1.00F, 0.98F, 0.90F, 0.72F, Mth.lerp(reveal, 0.32F, 0.78F) * visibility * tipTwinkle);
    }

    /**
     * Produces a subtle, uncanny mechanical strain: every ~4.5 seconds the minute hand tries to
     * push forward toward 00:00 by a few degrees before snapping back to 23:58.
     */
    private static float computeJammedMinuteStrain(float timeSeconds, float reveal) {
        if (reveal < 0.08F) return 0.0F;
        float cycle = timeSeconds % 4.6F;
        float push = 0.0F;
        if (cycle < 0.42F) {
            float t = cycle / 0.42F;
            push = Mth.sin(t * Mth.PI) * 3.8F;
        } else if (cycle < 0.70F) {
            // Tiny recoiling shudder after failing to cross 00:00
            float t = (cycle - 0.42F) / 0.28F;
            push = -Mth.sin(t * Mth.TWO_PI) * 0.75F * (1.0F - t);
        }
        return push * Mth.clamp(0.35F + reveal * 0.65F, 0.0F, 1.0F);
    }

    private static void drawSkyDisc(Matrix4f mat, float radius, float r, float g, float b, float alpha) {
        int segs = 40;
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
        emitSkyVertex(buf, mat, 0.0F, 0.0F, r, g, b, alpha);
        for (int i = 0; i <= segs; i++) {
            float ang = (i / (float) segs) * Mth.TWO_PI;
            emitSkyVertex(buf, mat, Mth.sin(ang) * radius, Mth.cos(ang) * radius, r, g, b, alpha);
        }
        tess.end();
    }

    private static void drawTexturedPlane(Matrix4f mat, ResourceLocation texture, float halfSize,
                                          float clockwiseRad, float r, float g, float b, float alpha) {
        RenderSystem.setShaderTexture(0, texture);
        float cos = Mth.cos(clockwiseRad);
        float sin = Mth.sin(clockwiseRad);

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        emitRotatedTexVertex(buf, mat, -halfSize, -halfSize, cos, sin, 0.0F, 1.0F, r, g, b, alpha);
        emitRotatedTexVertex(buf, mat, halfSize, -halfSize, cos, sin, 1.0F, 1.0F, r, g, b, alpha);
        emitRotatedTexVertex(buf, mat, halfSize, halfSize, cos, sin, 1.0F, 0.0F, r, g, b, alpha);
        emitRotatedTexVertex(buf, mat, -halfSize, halfSize, cos, sin, 0.0F, 0.0F, r, g, b, alpha);
        tess.end();
    }

    private static void drawStarSprite(Matrix4f mat, float cx, float cy, float halfSize,
                                       float r, float g, float b, float alpha) {
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        emitTexVertex(buf, mat, cx - halfSize, cy - halfSize, 0.0F, 1.0F, r, g, b, alpha);
        emitTexVertex(buf, mat, cx + halfSize, cy - halfSize, 1.0F, 1.0F, r, g, b, alpha);
        emitTexVertex(buf, mat, cx + halfSize, cy + halfSize, 1.0F, 0.0F, r, g, b, alpha);
        emitTexVertex(buf, mat, cx - halfSize, cy + halfSize, 0.0F, 0.0F, r, g, b, alpha);
        tess.end();
    }

    private static void drawFeatheredStarLine(Matrix4f mat, float x0, float y0, float x1, float y1,
                                              float halfWidth, float r, float g, float b, float peakAlpha) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = Mth.sqrt(dx * dx + dy * dy);
        if (len < 1e-4F) return;
        float px = (-dy / len) * halfWidth;
        float py = (dx / len) * halfWidth;
        float mx = (x0 + x1) * 0.5F;
        float my = (y0 + y1) * 0.5F;

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        // First half: fades in from 0 to peakAlpha
        emitSkyVertex(buf, mat, x0 - px, y0 - py, r, g, b, 0.0F);
        emitSkyVertex(buf, mat, x0 + px, y0 + py, r, g, b, 0.0F);
        emitSkyVertex(buf, mat, mx + px, my + py, r, g, b, peakAlpha);
        emitSkyVertex(buf, mat, mx - px, my - py, r, g, b, peakAlpha);
        // Second half: fades out from peakAlpha to 0
        emitSkyVertex(buf, mat, mx - px, my - py, r, g, b, peakAlpha);
        emitSkyVertex(buf, mat, mx + px, my + py, r, g, b, peakAlpha);
        emitSkyVertex(buf, mat, x1 + px, y1 + py, r, g, b, 0.0F);
        emitSkyVertex(buf, mat, x1 - px, y1 - py, r, g, b, 0.0F);
        tess.end();
    }

    private static void emitRotatedTexVertex(BufferBuilder buf, Matrix4f mat, float lx, float ly,
                                             float cos, float sin, float u, float v,
                                             float r, float g, float b, float a) {
        float rx = lx * cos + ly * sin;
        float ry = -lx * sin + ly * cos;
        emitTexVertex(buf, mat, rx, ry, u, v, r, g, b, a);
    }

    private static void emitTexVertex(BufferBuilder buf, Matrix4f mat, float lx, float ly,
                                      float u, float v, float r, float g, float b, float a) {
        float wx = SKY_CENTER.x + BASIS_U.x * lx + BASIS_V.x * ly;
        float wy = SKY_CENTER.y + BASIS_U.y * lx + BASIS_V.y * ly;
        float wz = SKY_CENTER.z + BASIS_U.z * lx + BASIS_V.z * ly;
        buf.vertex(mat, wx, wy, wz).uv(u, v).color(r, g, b, Mth.clamp(a, 0.0F, 1.0F)).endVertex();
    }

    private static void emitSkyVertex(BufferBuilder buf, Matrix4f mat, float lx, float ly,
                                      float r, float g, float b, float a) {
        float wx = SKY_CENTER.x + BASIS_U.x * lx + BASIS_V.x * ly;
        float wy = SKY_CENTER.y + BASIS_U.y * lx + BASIS_V.y * ly;
        float wz = SKY_CENTER.z + BASIS_U.z * lx + BASIS_V.z * ly;
        buf.vertex(mat, wx, wy, wz).color(r, g, b, Mth.clamp(a, 0.0F, 1.0F)).endVertex();
    }

    private ClientForestSkyOverlay() {}
}
