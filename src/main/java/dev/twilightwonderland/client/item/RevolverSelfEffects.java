package dev.twilightwonderland.client.item;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.revolver.Cartridge;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * First-person tension and visceral impact presentation for self-directed revolver actions:
 * - Aiming inward tightens FOV, darkens the peripheral tunnel, and triggers a tense heartbeat.
 * - Blank self-shots deliver a point-blank powder flash, involuntary flinch, and smoke veil (no blood).
 * - Live self-shots unleash a blinding blast, violent head-whip, arterial blackout flash,
 *   visceral blood splatters with gravity-dripping rivulets, tinnitus ringing, and dizzy recovery.
 */
final class RevolverSelfEffects {
    private static final ResourceLocation VEIN_VIGNETTE =
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "textures/hallucination/vein_vignette.png");
    private static final ResourceLocation BLOOD_SPLATTER =
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "textures/effects/revolver_blood_splatter.png");
    static final int LIVE_TICKS = 68;
    static final int BLANK_TICKS = 28;

    // Animated drip rivulets anchored directly to the major pools in revolver_blood_splatter.png:
    // {nx, ny, widthPx, maxLengthFraction, speed}
    private static final float[][] BLOOD_DRIPS = {
            {0.79F, 0.21F, 2.2F, 0.42F, 1.25F},
            {0.89F, 0.48F, 2.5F, 0.36F, 1.10F},
            {0.16F, 0.20F, 2.1F, 0.38F, 1.15F},
            {0.08F, 0.51F, 2.4F, 0.34F, 1.00F},
            {0.49F, 0.11F, 2.0F, 0.46F, 1.35F},
            {0.65F, 0.12F, 1.8F, 0.40F, 1.20F},
            {0.31F, 0.13F, 1.7F, 0.35F, 1.05F},
            {0.91F, 0.14F, 2.3F, 0.44F, 1.28F},
            {0.70F, 0.37F, 1.5F, 0.28F, 0.92F},
            {0.14F, 0.35F, 1.6F, 0.30F, 0.95F},
            {0.33F, 0.35F, 1.4F, 0.24F, 0.85F},
            {0.84F, 0.64F, 1.9F, 0.26F, 0.90F}
    };

    record Sample(
            float aimTension,
            float flashAlpha,
            int flashColor,
            float blackoutAlpha,
            float bloodAlpha,
            float dripProgress,
            float vignetteAlpha,
            boolean live,
            float intensity,
            float camPitch,
            float camYaw,
            float camRoll,
            float fovOffset
    ) {
        static final Sample REST = new Sample(0, 0, 0, 0, 0, 0, 0, false, 0, 0, 0, 0, 0);

        boolean hasOverlay() {
            return aimTension > 0.005F || flashAlpha > 0.005F || blackoutAlpha > 0.005F
                    || bloodAlpha > 0.005F || vignetteAlpha > 0.005F;
        }

        boolean hasCamera() {
            return Math.abs(camPitch) > 0.005F || Math.abs(camYaw) > 0.005F || Math.abs(camRoll) > 0.005F;
        }

        boolean hasFov() {
            return Math.abs(fovOffset) > 0.005F;
        }
    }

    private boolean shockActive;
    private boolean shockLive;
    private float shockIntensity;
    private float shockSide = 1.0F;
    private int shockTick;
    private int shockDuration;
    private int aimBeatTicks;
    private boolean playedImpactAudio;
    private boolean playedTinnitusAudio;

    void trigger(Cartridge cartridge, float side) {
        shockActive = true;
        shockLive = cartridge != Cartridge.BLANK;
        shockIntensity = cartridge == Cartridge.SCATTER ? 1.38F : shockLive ? 1.0F : 0.75F;
        shockSide = side >= 0.0F ? 1.0F : -1.0F;
        shockTick = 0;
        shockDuration = shockLive ? LIVE_TICKS : BLANK_TICKS;
        playedImpactAudio = false;
        playedTinnitusAudio = false;
    }

    void tick(float inward) {
        if (shockActive) {
            if (++shockTick >= shockDuration) {
                shockActive = false;
                shockTick = 0;
            }
        }
        if (inward > 0.55F && !shockActive) {
            aimBeatTicks++;
        } else {
            aimBeatTicks = 0;
        }
    }

    void audioTick(LocalPlayer player, float inward, boolean ownsAudio) {
        if (!ownsAudio) return;
        var hb = dev.twilightwonderland.sound.WonderlandSounds.HEARTBEAT_CLOSE.isPresent()
                ? dev.twilightwonderland.sound.WonderlandSounds.HEARTBEAT_CLOSE.get()
                : SoundEvents.WARDEN_HEARTBEAT;
        var tinnitus = dev.twilightwonderland.sound.WonderlandSounds.TINNITUS_RING.isPresent()
                ? dev.twilightwonderland.sound.WonderlandSounds.TINNITUS_RING.get()
                : SoundEvents.AMETHYST_BLOCK_RESONATE;
        if (shockActive) {
            if (!playedImpactAudio) {
                playedImpactAudio = true;
                dev.twilightwonderland.client.audio.WonderlandAudioDirector.triggerVacuumSilence(shockLive ? 70 : 40);
                if (shockLive) {
                    player.playSound(SoundEvents.GENERIC_EXPLODE, 0.50F * Math.min(1.2F, shockIntensity), 0.48F);
                    player.playSound(hb, 1.0F, 0.88F);
                } else {
                    player.playSound(hb, 0.78F, 0.96F);
                }
            }
            if (!playedTinnitusAudio && shockTick >= 2) {
                playedTinnitusAudio = true;
                player.playSound(tinnitus, shockLive ? 0.62F : 0.34F, shockLive ? 1.00F : 1.08F);
            }
            if (shockLive) {
                if (shockTick == 12 || shockTick == 26 || shockTick == 42) {
                    float fade = 1.0F - (shockTick / (float) LIVE_TICKS) * 0.45F;
                    player.playSound(hb, 0.92F * fade, 0.86F + shockTick * 0.002F);
                }
                if (shockTick == 18) {
                    player.playSound(SoundEvents.PLAYER_BREATH, 0.78F, 0.58F);
                }
            } else if (shockTick == 9) {
                player.playSound(SoundEvents.PLAYER_BREATH, 0.65F, 0.78F);
            }
            return;
        }
        if (inward > 0.65F && aimBeatTicks > 0 && aimBeatTicks % 18 == 1) {
            player.playSound(hb, 0.64F * inward, 0.94F);
        }
    }

    boolean wantsAudio(float inward) {
        return shockActive || inward > 0.65F;
    }

    Sample sample(float inward, float partialTick, float effectScale, float time) {
        float scale = Mth.clamp(effectScale, 0.0F, 1.0F);
        float age = shockActive ? shockTick + partialTick : -1.0F;
        return evaluate(inward, shockActive, shockLive, age, shockIntensity, shockSide, scale, time);
    }

    static Sample evaluate(float inward, boolean active, boolean live, float age,
                           float intensity, float side, float effectScale, float time) {
        float aim = Mth.clamp(inward, 0.0F, 1.0F);
        float tension = aim * aim * (3.0F - 2.0F * aim);
        float camPitch = 0.0F;
        float camYaw = 0.0F;
        float camRoll = 0.0F;
        float fovOffset = 0.0F;

        // Claustrophobic tunnel-vision focus while holding the barrel pointed at yourself.
        if (tension > 0.005F && effectScale > 0.0F) {
            fovOffset -= 5.8F * tension * effectScale;
            camRoll += side * (0.45F * Mth.sin(time * 0.24F) + 0.18F * Mth.sin(time * 1.15F)) * tension * effectScale;
            camPitch += 0.22F * Mth.cos(time * 0.19F) * tension * effectScale;
        }

        if (!active || !(age >= 0.0F)) {
            float aimVignette = tension * 0.52F * effectScale;
            return new Sample(tension, 0.0F, 0, 0.0F, 0.0F, 0.0F, aimVignette, false, 0.0F,
                    camPitch, camYaw, camRoll, fovOffset);
        }

        if (live) {
            float t = Mth.clamp(age / LIVE_TICKS, 0.0F, 1.0F);
            // 1) Blinding point-blank incandescent-to-arterial flash (0..5 ticks).
            float flashAlpha = age < 5.5F
                    ? (1.0F - ease(age, 0.4F, 5.5F)) * Mth.clamp(0.92F * intensity, 0.0F, 1.0F) * effectScale
                    : 0.0F;
            int flashColor = age < 1.6F ? 0xFFFCE6D8 : 0xFF9C0810;

            // 2) Brief brutal crimson-black concussive blackout (peaks ticks 1.2..5, recedes by tick 16).
            float blackout = ease(age, 0.6F, 2.2F) * (1.0F - ease(age, 4.5F, 17.5F));
            float blackoutAlpha = Mth.clamp(blackout * 0.84F * Math.min(1.18F, intensity), 0.0F, 0.92F) * effectScale;

            // 3) Visceral arterial splatter & creeping blood drips across the eyes.
            float bloodOn = ease(age, 0.4F, 2.2F);
            float bloodFade = 1.0F - ease(age, 36.0F, LIVE_TICKS);
            float pulse = 0.86F + 0.14F * Mth.sin(age * 0.42F);
            float bloodAlpha = Mth.clamp(bloodOn * bloodFade * 0.94F * Math.min(1.15F, intensity) * pulse, 0.0F, 0.98F) * effectScale;
            float dripProgress = Mth.clamp((age - 1.5F) / 48.0F, 0.0F, 1.0F);

            // 4) Deep crimson-black shock vignette that lingers and pulses with heartbeat.
            float vignetteAlpha = Mth.clamp((tension * 0.52F + bloodOn * (1.0F - ease(age, 28.0F, LIVE_TICKS)) * 0.86F * pulse),
                    0.0F, 0.95F) * effectScale;

            // 5) Violent head-whip + dizzy staggering sway.
            float whip = age < 20.0F ? RevolverRecoil.impulse(age, 0.36F, 0.92F) : 0.0F;
            float stagger = (1.0F - t) * (1.0F - t) * ease(age, 3.0F, 10.0F);
            float dizzyRoll = (5.5F * Mth.sin(age * 0.19F) + 2.4F * Mth.cos(age * 0.34F)) * stagger;
            float dizzyPitch = 3.2F * Mth.sin(age * 0.14F + 0.8F) * stagger;
            camPitch += (-19.5F * intensity * whip + dizzyPitch) * effectScale;
            camYaw += side * (13.5F * intensity * whip + 2.2F * Mth.cos(age * 0.16F) * stagger) * effectScale;
            camRoll += side * (24.0F * intensity * whip + dizzyRoll) * effectScale;

            // 6) Concussive FOV crush then disorienting wide shockwave rebound.
            float crush = age < 8.0F ? RevolverRecoil.impulse(age, 0.45F, 1.55F) : 0.0F;
            float widen = ease(age, 2.5F, 9.0F) * (1.0F - ease(age, 12.0F, 52.0F));
            fovOffset += (-13.5F * intensity * crush + 8.5F * intensity * widen) * effectScale;

            return new Sample(tension, flashAlpha, flashColor, blackoutAlpha, bloodAlpha, dripProgress,
                    vignetteAlpha, true, intensity, camPitch, camYaw, camRoll, fovOffset);
        }

        // Blank self-shot: point-blank hot powder flash + startled flinch + smoke vignette, NO blood.
        float flashAlpha = age < 4.5F ? (1.0F - ease(age, 0.2F, 4.5F)) * 0.58F * effectScale : 0.0F;
        float flinch = age < 14.0F ? RevolverRecoil.impulse(age, 0.48F, 1.35F) : 0.0F;
        float smokeFade = ease(age, 0.5F, 3.0F) * (1.0F - ease(age, 9.0F, BLANK_TICKS));
        float vignetteAlpha = Mth.clamp(tension * 0.52F + smokeFade * 0.42F, 0.0F, 0.72F) * effectScale;
        camPitch += (-7.8F * flinch) * effectScale;
        camYaw += side * (4.6F * flinch) * effectScale;
        camRoll += side * (8.8F * flinch) * effectScale;
        fovOffset += (-5.5F * flinch + 2.8F * smokeFade) * effectScale;

        return new Sample(tension, flashAlpha, 0xFFF7D8B0, 0.0F, 0.0F, 0.0F,
                vignetteAlpha, false, intensity, camPitch, camYaw, camRoll, fovOffset);
    }

    static void renderOverlay(GuiGraphics gui, int width, int height, Sample sample, float time) {
        if (!sample.hasOverlay()) return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        try {
            // 1. Peripheral tunnel / crimson-obsidian vignette.
            if (sample.vignetteAlpha() > 0.005F) {
                drawVignette(gui, width, height, sample.vignetteAlpha(), sample.live(), sample.aimTension(), time);
            }

            // 2. Arterial vein vignette + fluid high-velocity blood splatter texture + creeping wet rivulets.
            if (sample.bloodAlpha() > 0.01F) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.setShaderColor(0.72F, 0.04F, 0.07F, Mth.clamp(sample.bloodAlpha() * 0.55F, 0.0F, 0.65F));
                gui.blit(VEIN_VIGNETTE, 0, 0, 0, 0, width, height, width, height);

                // Fluid arterial splatter overlay; slight impact expansion on the first frames.
                float splatAlpha = Mth.clamp(sample.bloodAlpha() * 0.96F, 0.0F, 0.96F);
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, splatAlpha);
                gui.blit(BLOOD_SPLATTER, 0, 0, 0, 0, width, height, width, height);
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                gui.flush();

                // 3. Glossy dark crimson blood rivulets slowly creeping downward from the splatter pools.
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.disableCull();
                drawBloodDrips(gui.pose().last().pose(), width, height,
                        sample.bloodAlpha(), sample.dripProgress(), sample.intensity());
            }

            // 4. Concussive crimson-black near-blackout wave.
            if (sample.blackoutAlpha() > 0.005F) {
                int a = Mth.clamp(Math.round(sample.blackoutAlpha() * 255.0F), 0, 255);
                gui.fill(0, 0, width, height, (a << 24) | 0x1A0205);
            }

            // 5. Point-blank ignition blinding flash.
            if (sample.flashAlpha() > 0.005F) {
                int a = Mth.clamp(Math.round(sample.flashAlpha() * 255.0F), 0, 255);
                gui.fill(0, 0, width, height, (a << 24) | (sample.flashColor() & 0x00FFFFFF));
            }
            gui.flush();
        } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        }
    }

    private static void drawVignette(GuiGraphics gui, int width, int height, float alpha,
                                     boolean live, float aimTension, float time) {
        float beat = 0.88F + 0.12F * Mth.sin(time * 0.34F);
        int rimR = live ? 58 : (aimTension > 0.1F ? 22 : 18);
        int rimG = live ? 3 : 7;
        int rimB = live ? 8 : 11;
        int rimA = Mth.clamp(Math.round(alpha * 220.0F * beat), 0, 235);
        int vBand = Math.round(height * (0.26F + 0.18F * alpha));
        float hBand = width * (0.20F + 0.14F * alpha);
        int rimColor = (rimA << 24) | (rimR << 16) | (rimG << 8) | rimB;
        int clear = (rimR << 16) | (rimG << 8) | rimB;
        gui.fillGradient(0, 0, width, vBand, rimColor, clear);
        gui.fillGradient(0, height - vBand, width, height, clear, rimColor);

        if (live) {
            int washA = Mth.clamp(Math.round(alpha * 78.0F), 0, 96);
            if (washA > 2) gui.fill(0, 0, width, height, (washA << 24) | 0x52040A);
        }
        gui.flush();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Matrix4f pose = gui.pose().last().pose();
        drawHorizontalGradient(pose, 0.0F, hBand, height, rimR, rimG, rimB, rimA, 0);
        drawHorizontalGradient(pose, width - hBand, width, height, rimR, rimG, rimB, 0, rimA);
    }

    private static void drawHorizontalGradient(Matrix4f pose, float x0, float x1, float height,
                                               int r, int g, int b, int aLeft, int aRight) {
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        buf.vertex(pose, x0, 0.0F, 0.0F).color(r, g, b, aLeft).endVertex();
        buf.vertex(pose, x0, height, 0.0F).color(r, g, b, aLeft).endVertex();
        buf.vertex(pose, x1, 0.0F, 0.0F).color(r, g, b, aRight).endVertex();
        buf.vertex(pose, x1, height, 0.0F).color(r, g, b, aRight).endVertex();
        Tesselator.getInstance().end();
    }

    private static void drawBloodDrips(Matrix4f pose, int width, int height,
                                       float alpha, float dripProgress, float intensity) {
        if (dripProgress <= 0.01F) return;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        int count = intensity > 1.15F ? BLOOD_DRIPS.length : BLOOD_DRIPS.length - 3;
        int coreAlpha = Mth.clamp(Math.round(alpha * 226.0F), 0, 236);
        float dripCurve = dripProgress * (1.75F - 0.75F * dripProgress);

        for (int i = 0; i < count; i++) {
            float[] d = BLOOD_DRIPS[i];
            float x = d[0] * width;
            float topY = d[1] * height;
            float halfW = Math.max(1.0F, d[2] * (height / 270.0F) * 0.55F);
            float len = d[3] * height * dripCurve * d[4];
            if (len > 2.0F) {
                drawBloodDrip(pose, x, topY, len, halfW, 96, 4, 11, coreAlpha);
            }
        }
    }

    private static void drawBloodDrip(Matrix4f pose, float x, float topY, float length, float halfW,
                                      int r, int g, int b, int alpha) {
        int segments = 8;
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segments; i++) {
            float t = i / (float) segments;
            float y = topY + length * t;
            // Taper down the streak, then swell into a bulbous wet teardrop at the tip.
            float pinch = t < 0.78F ? Mth.lerp(t / 0.78F, 1.15F, 0.42F)
                    : Mth.lerp((t - 0.78F) / 0.22F, 0.42F, 1.35F);
            if (i == segments) pinch = 0.25F;
            float wobble = Mth.sin(t * 7.5F + x * 0.05F) * halfW * 0.35F;
            int segA = Math.round(alpha * (0.68F + 0.32F * t));
            buf.vertex(pose, x + wobble - halfW * pinch, y, 0.0F).color(r, g, b, segA).endVertex();
            buf.vertex(pose, x + wobble + halfW * pinch, y, 0.0F).color(r, g, b, segA).endVertex();
        }
        Tesselator.getInstance().end();
    }

    void reset() {
        shockActive = false;
        shockLive = false;
        shockTick = 0;
        shockDuration = 0;
        aimBeatTicks = 0;
        playedImpactAudio = false;
        playedTinnitusAudio = false;
    }

    private static float ease(float t, float start, float end) {
        float p = Mth.clamp((t - start) / Math.max(0.001F, end - start), 0.0F, 1.0F);
        return p * p * (3.0F - 2.0F * p);
    }
}
