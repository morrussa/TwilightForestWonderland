package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.firstperson.BondCinematic;
import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.client.firstperson.FirstPersonLayer;
import dev.twilightwonderland.client.guillotine.GuillotinePostEffect;
import dev.twilightwonderland.companion.PocketWatchSounds;
import dev.twilightwonderland.companion.WonderlandCompanion;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.EnumSet;
import java.util.Set;

/**
 * First-person eldritch sensory cinematic for embracing/kissing the White Rabbit Stopped at 00:00:
 * macro breath-close intimacy -> arterial capillary bleed & trembling phantom 00:00 clockface ->
 * 100% opaque abyssal fold with blazing crimson-gold 00:00 retinal afterimage & radial fracture rays ->
 * violent vertigo dolly-zoom stumble through empty air -> 152° whip-back glance at empty space ->
 * silent realization looking down at your newly pale lace-sleeved rabbit hands.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class RabbitHugCinematicClient implements FirstPersonLayer {
    public static final RabbitHugCinematicClient INSTANCE = new RabbitHugCinematicClient();

    private static final ResourceLocation VEIN_VIGNETTE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/hallucination/vein_vignette.png");

    private boolean active;
    private boolean kiss;
    private int durationTicks;
    private int elapsedTicks;
    private Vec3 startEye = Vec3.ZERO;
    private Vec3 rabbitCenter = Vec3.ZERO;
    private float startYaw;
    private float startPitch;
    private float targetYaw;
    private float targetPitch;
    private boolean playedFirstBeat;
    private boolean playedSyncTick;
    private boolean playedKissBreath;
    private boolean playedKissDissonance;
    private boolean playedPhaseSlip;
    private boolean playedStumbleStep1;
    private boolean playedStumbleStep2;
    private boolean playedCaseLatch;
    private boolean playedInnerPulse;
    private CameraType savedCameraType;
    private boolean capturedCamera;

    private RabbitHugCinematicClient() {}

    public static boolean isActive() {
        return INSTANCE.active;
    }

    public static boolean isControllingCamera() {
        return INSTANCE.active;
    }

    /** Common voluntary-scene gate also checked by the talk key, watch wheel, rewind and whisper HUD. */
    public static boolean isLockingInput() {
        return INSTANCE.active || BondCinematic.isLockingInput();
    }

    /** Hides the companion entity once the opaque abyssal fold begins so hollow mesh NEVER clips the camera. */
    public static boolean shouldHideCompanion(WonderlandCompanion companion) {
        if (!INSTANCE.active || companion == null) return false;
        float t = INSTANCE.elapsedTicks / 20.0F;
        return RabbitHugTimeline.sample(t, INSTANCE.kiss).hideCompanion();
    }

    public static void start(Vec3 rabbitPos, boolean kiss, int durationTicks) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;

        if (!INSTANCE.capturedCamera) {
            INSTANCE.savedCameraType = mc.options.getCameraType();
            INSTANCE.capturedCamera = true;
        }
        mc.options.setCameraType(CameraType.FIRST_PERSON);

        Vec3 eye = player.getEyePosition(1.0F);
        // Aim directly at her face/eyes (y + 1.46) rather than neck/collar!
        Vec3 rabbitEye = rabbitPos.add(0.0, 1.46, 0.0);
        Vec3 dir = rabbitEye.subtract(eye);
        double horiz = Math.max(0.001, Math.hypot(dir.x, dir.z));
        float yawToRabbit = (float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90.0F;
        float pitchToRabbit = (float) (-(Mth.atan2(dir.y, horiz) * Mth.RAD_TO_DEG));

        INSTANCE.active = true;
        INSTANCE.kiss = kiss;
        INSTANCE.durationTicks = Math.max(50, durationTicks);
        INSTANCE.elapsedTicks = 0;
        INSTANCE.startEye = eye;
        INSTANCE.rabbitCenter = rabbitEye;
        INSTANCE.startYaw = player.getYRot();
        INSTANCE.startPitch = player.getXRot();
        INSTANCE.targetYaw = yawToRabbit;
        INSTANCE.targetPitch = Mth.clamp(pitchToRabbit, -32.0F, 24.0F);
        INSTANCE.playedFirstBeat = false;
        INSTANCE.playedSyncTick = false;
        INSTANCE.playedKissBreath = false;
        INSTANCE.playedKissDissonance = false;
        INSTANCE.playedPhaseSlip = false;
        INSTANCE.playedStumbleStep1 = false;
        INSTANCE.playedStumbleStep2 = false;
        INSTANCE.playedCaseLatch = false;
        INSTANCE.playedInnerPulse = false;
        dev.twilightwonderland.client.audio.WonderlandAudioDirector.triggerVacuumSilence(durationTicks + 15);
    }

    public static void abort() {
        INSTANCE.finishAndRestore();
    }

    private void finishAndRestore() {
        active = false;
        elapsedTicks = 0;
        GuillotinePostEffect.release();
        if (capturedCamera) {
            Minecraft mc = Minecraft.getInstance();
            if (savedCameraType != null) {
                mc.options.setCameraType(savedCameraType);
            }
            capturedCamera = false;
            savedCameraType = null;
        }
    }

    public static Vec3 computeCameraWorldPos(float partialTick) {
        float t = (INSTANCE.elapsedTicks + partialTick) / 20.0F;
        RabbitHugTimeline.Pose pose = RabbitHugTimeline.sample(t, INSTANCE.kiss);
        Vec3 delta = INSTANCE.rabbitCenter.subtract(INSTANCE.startEye);
        Vec3 base = INSTANCE.startEye.add(delta.scale(pose.forwardProgress()));
        return new Vec3(base.x, base.y + pose.verticalOffset(), base.z);
    }

    @Override
    public Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        if (!active) return Set.of();
        return EnumSet.allOf(FirstPersonChannel.class);
    }

    @Override
    public void tick(FirstPersonFrame frame) {
        if (!active) return;
        elapsedTicks++;
        if (elapsedTicks >= durationTicks || elapsedTicks > 180) {
            finishAndRestore();
            return;
        }
        Minecraft mc = frame.minecraft();
        if (!mc.options.getCameraType().isFirstPerson()) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
    }

    @Override
    public void audioTick(FirstPersonFrame frame, boolean ownsAudio) {
        if (!ownsAudio || !active) return;
        LocalPlayer player = frame.player();
        float t = elapsedTicks / 20.0F;
        float passAt = kiss ? RabbitHugTimeline.KISS_PASS_THROUGH_SEC : RabbitHugTimeline.HUG_PASS_THROUGH_SEC;

        var tickSound = PocketWatchSounds.TICK.isPresent() ? PocketWatchSounds.TICK.get() : SoundEvents.UI_BUTTON_CLICK.value();
        var lockSound = PocketWatchSounds.LOCK.isPresent() ? PocketWatchSounds.LOCK.get() : SoundEvents.AMETHYST_BLOCK_RESONATE;
        var closeSound = PocketWatchSounds.CLOSE.isPresent() ? PocketWatchSounds.CLOSE.get() : SoundEvents.IRON_TRAPDOOR_CLOSE;

        // Beat 1: Warm close breath & real chest heartbeat syncing into slow brass clockwork
        var heartbeatClose = dev.twilightwonderland.sound.WonderlandSounds.HEARTBEAT_CLOSE.isPresent()
                ? dev.twilightwonderland.sound.WonderlandSounds.HEARTBEAT_CLOSE.get() : SoundEvents.WARDEN_HEARTBEAT;
        var chestPulse = dev.twilightwonderland.sound.WonderlandSounds.CHEST_CLOCK_PULSE.isPresent()
                ? dev.twilightwonderland.sound.WonderlandSounds.CHEST_CLOCK_PULSE.get() : SoundEvents.WARDEN_HEARTBEAT;
        var rabbitBreath = dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.isPresent()
                ? dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.get() : SoundEvents.PLAYER_BREATH;
        var eerieGiggle = dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()
                ? dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.get() : SoundEvents.AMETHYST_BLOCK_CHIME;

        if (!playedFirstBeat && t >= 0.35F) {
            playedFirstBeat = true;
            player.playSound(heartbeatClose, 0.72F, 0.94F);
            player.playSound(rabbitBreath, 0.56F, 1.00F);
        }
        if (!playedSyncTick && t >= 0.88F) {
            playedSyncTick = true;
            player.playSound(chestPulse, 0.80F, 0.92F);
            player.playSound(tickSound, 0.42F, 0.60F);
        }

        // Beat 2 (Lv.3 Kiss): Intimate close breath -> deep eldritch sub-bass resonance & fractured giggle
        if (kiss && !playedKissBreath && t >= 1.28F) {
            playedKissBreath = true;
            player.playSound(rabbitBreath, 0.66F, 0.96F);
            player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.30F, 1.24F);
        }
        if (kiss && !playedKissDissonance && t >= 1.85F) {
            playedKissDissonance = true;
            player.playSound(chestPulse, 0.86F, 0.82F);
            player.playSound(eerieGiggle, 0.36F, 0.94F);
        }

        // Beat 3: 00:00 Abyssal Fold — heavy brass lock + sub-bass bell + crisp glass fracture + stumbling footsteps
        if (!playedPhaseSlip && t >= passAt - 0.08F) {
            playedPhaseSlip = true;
            player.playSound(lockSound, 0.95F, 0.52F);
            player.playSound(SoundEvents.BEACON_DEACTIVATE, 0.55F, 0.42F);
            player.playSound(SoundEvents.GLASS_BREAK, 0.38F, 0.56F);
            if (dev.twilightwonderland.sound.WonderlandSounds.REAR_BREATH.isPresent()) {
                player.playSound(dev.twilightwonderland.sound.WonderlandSounds.REAR_BREATH.get(), 0.48F, 0.92F);
            }
        }
        if (!playedStumbleStep1 && t >= passAt + 0.16F) {
            playedStumbleStep1 = true;
            player.playSound(SoundEvents.STONE_STEP, 0.72F, 0.84F);
        }
        if (!playedStumbleStep2 && t >= passAt + 0.36F) {
            playedStumbleStep2 = true;
            player.playSound(SoundEvents.STONE_STEP, 0.58F, 0.72F);
        }
        if (!playedCaseLatch && t >= passAt + 0.62F) {
            playedCaseLatch = true;
            player.playSound(closeSound, 0.76F, 0.72F);
        }

        // Beat 4: Quiet, impossibly close chest-cavity clockwork pulse inside your own newly-rabbit chest
        if (!playedInnerPulse && t >= passAt + 1.72F) {
            playedInnerPulse = true;
            player.playSound(chestPulse, 0.78F, 0.88F);
            if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GASP.isPresent()) {
                player.playSound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GASP.get(), 0.32F, 0.92F);
            }
        }
    }

    @Override
    public boolean hands(FirstPersonFrame frame, RenderHandEvent event) {
        // Hide hands during embrace, abyssal fold, and the 152° empty-air glance-back;
        // reveal the newly pale lace-sleeved rabbit hands right as your gaze drops down!
        float passAt = kiss ? RabbitHugTimeline.KISS_PASS_THROUGH_SEC : RabbitHugTimeline.HUG_PASS_THROUGH_SEC;
        float t = (elapsedTicks + event.getPartialTick()) / 20.0F;
        return active && t < passAt + 1.42F;
    }

    @Override
    public void camera(FirstPersonFrame frame, ViewportEvent.ComputeCameraAngles event) {
        if (!active) return;
        float t = (elapsedTicks + (float) event.getPartialTick()) / 20.0F;
        RabbitHugTimeline.Pose pose = RabbitHugTimeline.sample(t, kiss);
        float lookBlend = RabbitHugTimeline.smoothstep(0.0F, 0.55F, t);
        float yawDelta = Mth.wrapDegrees(targetYaw - startYaw);
        event.setYaw(startYaw + yawDelta * lookBlend + pose.yawOffsetDeg());
        float basePitch = Mth.lerp(lookBlend, startPitch, targetPitch);
        event.setPitch(Mth.clamp(basePitch + pose.pitchOffsetDeg(), -82.0F, 82.0F));
        event.setRoll(pose.rollDeg());
    }

    @Override
    public void fov(FirstPersonFrame frame, ViewportEvent.ComputeFov event) {
        if (!active || !event.usedConfiguredFov()) return;
        float t = (elapsedTicks + (float) event.getPartialTick()) / 20.0F;
        RabbitHugTimeline.Pose pose = RabbitHugTimeline.sample(t, kiss);
        event.setFOV(event.getFOV() * pose.fovScale());
    }

    @Override
    public void overlay(FirstPersonFrame frame, GuiGraphics gui) {
        if (!active) return;
        Minecraft mc = frame.minecraft();
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        float t = (elapsedTicks + frame.partialTick()) / 20.0F;
        RabbitHugTimeline.Pose pose = RabbitHugTimeline.sample(t, kiss);

        // 0. Real GPU Gaussian lens defocus, double-vision & radial chromatic aberration
        boolean gpuPost = false;
        if (pose.blurStrength() > 0.01F && pose.blackoutAlpha() < 0.98F) {
            gpuPost = GuillotinePostEffect.apply(mc, pose.blurStrength(), t, false, frame.partialTick());
        }

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        try {
            Matrix4f mat = gui.pose().last().pose();

            // 1. Intimate rose-wine peripheral glow shifting into eldritch arterial crimson-indigo pressure
            if (pose.warmAlpha() > 0.01F && pose.blackoutAlpha() < 0.98F) {
                int a = Mth.clamp(Math.round(pose.warmAlpha() * 200.0F), 0, 200);
                int band = Math.max(36, height / 2 - height / 10);
                int color = kiss ? 0xA8183C : 0x562468;
                gui.fillGradient(0, 0, width, band, (a << 24) | color, color);
                gui.fillGradient(0, height - band, width, height, color, (a << 24) | color);
                if (kiss) {
                    int tintA = Mth.clamp(Math.round(pose.warmAlpha() * 48.0F), 0, 56);
                    gui.fill(0, 0, width, height, (tintA << 24) | 0x3A0818);
                }
            }

            if (!gpuPost && pose.blurStrength() > 0.05F && pose.blackoutAlpha() < 0.98F) {
                int haze = Mth.clamp(Math.round(pose.blurStrength() * 76.0F), 0, 108);
                gui.fill(0, 0, width, height, (haze << 24) | 0x10081A);
            }

            // 2. Creeping capillary vein vignette pulsing with heartbeat
            if (pose.veinAlpha() > 0.01F && pose.blackoutAlpha() < 0.98F) {
                gui.flush();
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                float veinBoost = Mth.clamp(pose.veinAlpha() * (0.85F + 0.25F * pose.pulseShock()), 0.0F, 0.94F);
                RenderSystem.setShaderColor(1.0F, kiss ? 0.65F : 0.80F, kiss ? 0.78F : 0.92F, veinBoost);
                gui.blit(VEIN_VIGNETTE, 0, 0, 0, 0, width, height, width, height);
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            }

            gui.flush();

            // 3. Soft feathered eldritch heartbeat shockwave (only once atmosphere darkens — never a harsh daylight UI circle!)
            if (pose.pulseShock() > 0.04F && (pose.warmAlpha() > 0.20F || pose.veinAlpha() > 0.20F) && pose.blackoutAlpha() < 0.92F) {
                float mood = Mth.clamp(Math.max(pose.warmAlpha(), pose.veinAlpha()) * 1.35F, 0.0F, 1.0F);
                drawEldritchPulseHalo(mat, width, height, t, pose.pulseShock() * mood, kiss);
            }

            // 4. Phantom 00:00 gothic clockface halo bleeding over vision during embrace/kiss buildup
            if (pose.clockAlpha() > 0.02F && pose.blackoutAlpha() < 0.85F) {
                drawZeroHourClockOverlay(mat, width, height, t,
                        pose.clockAlpha() * (1.0F - pose.blackoutAlpha() * 0.6F),
                        pose.clockSnapZero(), false, kiss);
            }

            // 5. Curved eyelids (tender half-shut -> slams 100% closed during abyssal fold!)
            if (pose.eyelidClose() > 0.01F && pose.blackoutAlpha() < 0.99F) {
                drawCurvedEyelids(mat, width, height, pose.eyelidClose());
            }

            // 6. 100% OPAQUE abyssal indigo-black fold hiding the spatial overlap (ZERO hollow mesh clipping!)
            if (pose.blackoutAlpha() > 0.01F) {
                int ba = Mth.clamp(Math.round(pose.blackoutAlpha() * 255.0F), 0, 255);
                gui.fill(0, 0, width, height, (ba << 24) | 0x05020A);
                gui.flush();
            }

            // 7. HIGH-IMPACT RETINAL AFTERIMAGE BURNED INTO THE DARKNESS AT 00:00!
            //    Re-enable alpha blending after gui.flush() (RenderType.gui() resets blend state) so the
            //    radial crimson glow & fracture rays feather smoothly into the pitch-black abyss!
            if (pose.fractureAlpha() > 0.02F) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.disableCull();
                drawRetinalFractureAndZeroClock(mat, width, height, t,
                        pose.fractureAlpha(), pose.clockSnapZero(), pose.blackoutAlpha(), kiss);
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

    private static void drawEldritchPulseHalo(Matrix4f pose, int width, int height, float t, float shock, boolean kiss) {
        // Multi-band feathered radial gloom shockwave (soft atmospheric bleed, zero harsh vector ring)
        float cx = width * 0.5F;
        float cy = height * 0.5F;
        float maxR = (float) Math.hypot(cx, cy);
        float innerR = maxR * Mth.lerp(shock, 0.72F, 0.44F);
        int r = kiss ? 128 : 64;
        int g = kiss ? 12 : 18;
        int b = kiss ? 34 : 88;
        int outerA = Mth.clamp(Math.round(shock * (kiss ? 135.0F : 95.0F)), 0, 145);
        drawFeatheredVignetteRing(pose, cx, cy, innerR, maxR * 1.06F, 64, r, g, b, 0, outerA);
    }

    private static void drawFeatheredVignetteRing(Matrix4f pose, float cx, float cy, float innerR, float outerR, int segs,
                                                  int r, int g, int b, int innerA, int outerA) {
        if (outerA <= 1 && innerA <= 1) return;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segs; i++) {
            float ang = (i / (float) segs) * Mth.TWO_PI;
            float cos = Mth.cos(ang);
            float sin = Mth.sin(ang);
            buf.vertex(pose, cx + cos * innerR, cy + sin * innerR, 0.0F).color(r, g, b, innerA).endVertex();
            buf.vertex(pose, cx + cos * outerR, cy + sin * outerR, 0.0F).color(r, g, b, outerA).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());
    }

    private static void drawZeroHourClockOverlay(Matrix4f pose, int width, int height, float t,
                                                 float alpha, float snapZero, boolean afterimage, boolean kiss) {
        float cx = width * 0.5F;
        float cy = height * 0.5F;
        float minDim = Math.min(width, height);
        // Subtle antique halo during kiss buildup; bold, commanding gilded-brass & arterial-crimson 00:00 dial in the fold!
        float radius = minDim * (afterimage ? 0.35F : 0.38F);

        int brassR = afterimage ? 236 : 208;
        int brassG = afterimage ? 202 : 178;
        int brassB = afterimage ? 130 : 124;
        int bloodR = afterimage ? 216 : (kiss ? 176 : 132);
        int bloodG = afterimage ? 36 : (kiss ? 34 : 58);
        int bloodB = afterimage ? 72 : (kiss ? 62 : 122);

        int ringA = Mth.clamp(Math.round(alpha * (afterimage ? 235.0F : 76.0F)), 0, 245);
        int subA = Mth.clamp(Math.round(alpha * (afterimage ? 165.0F : 50.0F)), 0, 200);

        float thick = Math.max(1.2F, minDim * (afterimage ? 0.0082F : 0.0034F));
        drawRing(pose, cx, cy, radius - thick, radius + thick, 72, brassR, brassG, brassB, ringA);
        drawRing(pose, cx, cy, radius * 0.90F - thick * 0.6F, radius * 0.90F + thick * 0.6F, 64, bloodR, bloodG, bloodB, subA);

        for (int i = 0; i < 12; i++) {
            float ang = -Mth.HALF_PI + (i / 12.0F) * Mth.TWO_PI;
            boolean zeroMark = (i == 0);
            boolean cardinal = (i % 3 == 0);
            float inner = radius * (zeroMark ? 0.68F : (cardinal ? 0.78F : 0.85F));
            float outer = radius * (zeroMark ? 1.07F : 0.98F);
            float w = zeroMark ? thick * 1.85F : (cardinal ? thick * 1.20F : thick * 0.70F);
            int tr = zeroMark ? 255 : brassR;
            int tg = zeroMark ? 232 : brassG;
            int tb = zeroMark ? 172 : brassB;
            drawOrientedBar(pose, cx, cy, ang, inner, outer, w, tr, tg, tb, ringA);
        }

        float jitter = (1.0F - snapZero) * (0.36F * Mth.sin(t * 22.0F) + 0.18F * Mth.cos(t * 36.0F));
        float minuteAng = -Mth.HALF_PI + (1.0F - snapZero) * (-0.32F + jitter);
        float hourAng = -Mth.HALF_PI + (1.0F - snapZero) * (0.14F - jitter * 0.35F);

        drawOrientedBar(pose, cx, cy, minuteAng, -radius * 0.08F, radius * 0.78F, thick * 1.18F, brassR, brassG, brassB, ringA);
        drawOrientedBar(pose, cx, cy, hourAng, -radius * 0.06F, radius * 0.54F, thick * 1.60F, bloodR, bloodG, bloodB, ringA);

        drawRing(pose, cx, cy, 0.0F, Math.max(2.6F, thick * 2.1F), 20, bloodR, bloodG, bloodB, ringA);
    }

    private static void drawRetinalFractureAndZeroClock(Matrix4f pose, int width, int height, float t,
                                                        float fracture, float snapZero, float blackout, boolean kiss) {
        float cx = width * 0.5F;
        float cy = height * 0.5F;
        float minDim = Math.min(width, height);
        float maxR = (float) Math.hypot(cx, cy);

        // 0. Silky blended arterial-crimson radial bloom behind the 00:00 fold
        if (blackout > 0.25F) {
            int bloomA = Mth.clamp(Math.round(fracture * blackout * (kiss ? 108.0F : 80.0F)), 0, 120);
            drawFeatheredVignetteRing(pose, cx, cy, 0.0F, minDim * 0.56F, 48, 138, 14, 34, bloomA, 0);
        }

        // 1. Forceful full-screen radial fracture rays shooting across the darkness from 00:00 (visceral pass-through punch!)
        int rayCount = kiss ? 18 : 14;
        int rayA = Mth.clamp(Math.round(fracture * (115.0F + blackout * 115.0F)), 0, 230);
        for (int i = 0; i < rayCount; i++) {
            float baseAng = (i / (float) rayCount) * Mth.TWO_PI + 0.19F * Mth.sin(i * 3.7F);
            float inner = minDim * (0.12F + 0.06F * (i % 3));
            float outer = maxR * (0.55F + 0.45F * ((i * 7) % 5) / 4.0F) * (0.68F + 0.32F * fracture);
            float w = (i % 4 == 0 ? 2.1F : 1.05F);
            boolean red = (i % 3 == 0);
            drawOrientedBar(pose, cx, cy, baseAng, inner, outer, w,
                    red ? 218 : 244, red ? 32 : 220, red ? 68 : 168,
                    Mth.clamp(Math.round(rayA * (red ? 0.82F : 0.62F)), 0, 230));
        }

        // 2. Bold gilded-brass & crimson 00:00 clockface locked onto the darkness
        drawZeroHourClockOverlay(pose, width, height, t, Mth.clamp(fracture * (0.75F + blackout * 0.45F), 0.0F, 1.0F),
                snapZero, true, kiss);

        // 3. Contracting arterial-crimson pupil ring + silky inner glow at exact 00:00 snap
        float pupilR = minDim * Mth.lerp(snapZero, 0.24F, 0.055F);
        int pupilA = Mth.clamp(Math.round(fracture * blackout * 195.0F), 0, 215);
        if (pupilA > 4) {
            drawFeatheredVignetteRing(pose, cx, cy, pupilR * 0.65F, pupilR * 1.9F, 48, 200, 20, 54, pupilA, 0);
            drawRing(pose, cx, cy, pupilR, pupilR + Math.max(2.6F, minDim * 0.015F), 48, 242, 68, 98, pupilA);
        }
    }

    private static void drawRing(Matrix4f pose, float cx, float cy, float innerR, float outerR, int segs,
                                 int r, int g, int b, int a) {
        if (a <= 1 || outerR <= innerR) return;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segs; i++) {
            float ang = (i / (float) segs) * Mth.TWO_PI;
            float cos = Mth.cos(ang);
            float sin = Mth.sin(ang);
            buf.vertex(pose, cx + cos * innerR, cy + sin * innerR, 0.0F).color(r, g, b, a).endVertex();
            buf.vertex(pose, cx + cos * outerR, cy + sin * outerR, 0.0F).color(r, g, b, a).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());
    }

    private static void drawOrientedBar(Matrix4f pose, float cx, float cy, float ang,
                                        float r0, float r1, float halfWidth,
                                        int r, int g, int b, int a) {
        if (a <= 1) return;
        float dx = Mth.cos(ang);
        float dy = Mth.sin(ang);
        float px = -dy * halfWidth;
        float py = dx * halfWidth;
        float x0 = cx + dx * r0;
        float y0 = cy + dy * r0;
        float x1 = cx + dx * r1;
        float y1 = cy + dy * r1;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        buf.vertex(pose, x0 - px, y0 - py, 0.0F).color(r, g, b, a).endVertex();
        buf.vertex(pose, x0 + px, y0 + py, 0.0F).color(r, g, b, a).endVertex();
        buf.vertex(pose, x1 - px, y1 - py, 0.0F).color(r, g, b, a).endVertex();
        buf.vertex(pose, x1 + px, y1 + py, 0.0F).color(r, g, b, a).endVertex();
        BufferUploader.drawWithShader(buf.end());
    }

    private static void drawCurvedEyelids(Matrix4f pose, int width, int height, float close) {
        close = Mth.clamp(close, 0.0F, 1.0F);
        float halfH = height * 0.5F;
        int segments = 64;
        float feather = Math.max(16.0F, height * (0.16F * (1.0F - close * 0.55F)));
        float arch = height * 0.11F * (1.0F - close * 0.85F);

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();

        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segments; i++) {
            float u = i / (float) segments;
            float x = u * width;
            float nx = u * 2.0F - 1.0F;
            float y = Mth.clamp(close * (halfH + 4.0F) + nx * nx * arch, 0.0F, height);
            buf.vertex(pose, x, 0.0F, 0.0F).color(5, 2, 10, 255).endVertex();
            buf.vertex(pose, x, y, 0.0F).color(5, 2, 10, 255).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());

        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segments; i++) {
            float u = i / (float) segments;
            float x = u * width;
            float nx = u * 2.0F - 1.0F;
            float y = Mth.clamp(height - (close * (halfH + 4.0F) + nx * nx * arch), 0.0F, height);
            buf.vertex(pose, x, y, 0.0F).color(5, 2, 10, 255).endVertex();
            buf.vertex(pose, x, height, 0.0F).color(5, 2, 10, 255).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());

        if (close < 0.99F) {
            buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
            for (int i = 0; i <= segments; i++) {
                float u = i / (float) segments;
                float x = u * width;
                float nx = u * 2.0F - 1.0F;
                float y0 = Mth.clamp(close * (halfH + 4.0F) + nx * nx * arch, 0.0F, height);
                float y1 = Math.min(height, y0 + feather);
                buf.vertex(pose, x, y0, 0.0F).color(5, 2, 10, 235).endVertex();
                buf.vertex(pose, x, y1, 0.0F).color(5, 2, 10, 0).endVertex();
            }
            BufferUploader.drawWithShader(buf.end());

            buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
            for (int i = 0; i <= segments; i++) {
                float u = i / (float) segments;
                float x = u * width;
                float nx = u * 2.0F - 1.0F;
                float y1 = Mth.clamp(height - (close * (halfH + 4.0F) + nx * nx * arch), 0.0F, height);
                float y0 = Math.max(0.0F, y1 - feather);
                buf.vertex(pose, x, y0, 0.0F).color(5, 2, 10, 0).endVertex();
                buf.vertex(pose, x, y1, 0.0F).color(5, 2, 10, 235).endVertex();
            }
            BufferUploader.drawWithShader(buf.end());
        }
    }

    @Override
    public void reset() {
        finishAndRestore();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        INSTANCE.finishAndRestore();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!isLockingInput()) return;
        var input = event.getInput();
        input.forwardImpulse = 0.0F;
        input.leftImpulse = 0.0F;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onInteractionInput(InputEvent.InteractionKeyMappingTriggered event) {
        if (isLockingInput()) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        if (isLockingInput()) {
            event.setCanceled(true);
        }
    }
}
