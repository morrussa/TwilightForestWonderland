package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.client.firstperson.FirstPersonLayer;
import dev.twilightwonderland.client.guillotine.GuillotinePostEffect;
import dev.twilightwonderland.companion.PocketWatchSounds;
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
 * First-person sensory cinematic for embracing the White Rabbit:
 * warm, breath-close intimacy (and Lv.3 kiss) -> heartbeat syncing into cold brass clockwork ->
 * curved eyelids & optical double-vision -> sudden hollow non-Euclidean stumble through her ->
 * silent glance back at empty air and down at your newly pale lace-sleeved hands.
 * Deliberately wordless: zero tutorial text, zero narration.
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

    public static boolean isLockingInput() {
        return INSTANCE.active;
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
        Vec3 rabbitEye = rabbitPos.add(0.0, 1.38, 0.0);
        Vec3 dir = rabbitEye.subtract(eye);
        double horiz = Math.max(0.001, Math.hypot(dir.x, dir.z));
        float yawToRabbit = (float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90.0F;
        float pitchToRabbit = (float) (-(Mth.atan2(dir.y, horiz) * Mth.RAD_TO_DEG));

        INSTANCE.active = true;
        INSTANCE.kiss = kiss;
        INSTANCE.durationTicks = Math.max(40, durationTicks);
        INSTANCE.elapsedTicks = 0;
        INSTANCE.startEye = eye;
        INSTANCE.rabbitCenter = rabbitEye;
        INSTANCE.startYaw = player.getYRot();
        INSTANCE.startPitch = player.getXRot();
        INSTANCE.targetYaw = yawToRabbit;
        INSTANCE.targetPitch = Mth.clamp(pitchToRabbit, -45.0F, 45.0F);
        INSTANCE.playedFirstBeat = false;
        INSTANCE.playedSyncTick = false;
        INSTANCE.playedKissBreath = false;
        INSTANCE.playedKissDissonance = false;
        INSTANCE.playedPhaseSlip = false;
        INSTANCE.playedStumbleStep1 = false;
        INSTANCE.playedStumbleStep2 = false;
        INSTANCE.playedCaseLatch = false;
        INSTANCE.playedInnerPulse = false;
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
        if (elapsedTicks >= durationTicks || elapsedTicks > 160) {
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

        // Beat 1: Warm close breath & heartbeat subtly accompanied by a slow brass tick inside her chest
        if (!playedFirstBeat && t >= 0.35F) {
            playedFirstBeat = true;
            player.playSound(SoundEvents.WARDEN_HEARTBEAT, 0.56F, 0.90F);
            player.playSound(SoundEvents.PLAYER_BREATH, 0.38F, 1.08F);
        }
        if (!playedSyncTick && t >= 0.90F) {
            playedSyncTick = true;
            player.playSound(SoundEvents.WARDEN_HEARTBEAT, 0.64F, 0.82F);
            player.playSound(tickSound, 0.44F, 0.62F);
        }

        // Beat 2 (Lv.3 Kiss): Intimate close breath, then heartbeat fractures into hollow eldritch resonance
        if (kiss && !playedKissBreath && t >= 1.28F) {
            playedKissBreath = true;
            player.playSound(SoundEvents.PLAYER_BREATH, 0.50F, 1.24F);
            player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.34F, 1.32F);
        }
        if (kiss && !playedKissDissonance && t >= 1.88F) {
            playedKissDissonance = true;
            player.playSound(SoundEvents.WARDEN_HEARTBEAT, 0.72F, 0.64F);
            player.playSound(tickSound, 0.52F, 0.52F);
            player.playSound(SoundEvents.SCULK_VEIN_STEP, 0.42F, 0.58F);
        }

        // Beat 3: Non-Euclidean hollow pass-through -> stumbling footsteps -> 00:00 watch case snapping shut
        if (!playedPhaseSlip && t >= passAt - 0.06F) {
            playedPhaseSlip = true;
            player.playSound(lockSound, 0.82F, 0.58F);
            player.playSound(SoundEvents.BEACON_DEACTIVATE, 0.46F, 0.46F);
            player.playSound(SoundEvents.ENDERMAN_STARE, 0.24F, 0.54F);
        }
        if (!playedStumbleStep1 && t >= passAt + 0.14F) {
            playedStumbleStep1 = true;
            player.playSound(SoundEvents.STONE_STEP, 0.66F, 0.88F);
        }
        if (!playedStumbleStep2 && t >= passAt + 0.32F) {
            playedStumbleStep2 = true;
            player.playSound(SoundEvents.STONE_STEP, 0.52F, 0.76F);
        }
        if (!playedCaseLatch && t >= passAt + 0.58F) {
            playedCaseLatch = true;
            player.playSound(closeSound, 0.68F, 0.78F);
        }

        // Beat 4: One quiet, impossibly close heartbeat + tick coming from inside your own chest
        if (!playedInnerPulse && t >= passAt + 1.15F) {
            playedInnerPulse = true;
            player.playSound(SoundEvents.WARDEN_HEARTBEAT, 0.48F, 0.78F);
            player.playSound(tickSound, 0.32F, 0.74F);
        }
    }

    @Override
    public boolean hands(FirstPersonFrame frame, RenderHandEvent event) {
        // Hide hands during the embrace and pass-through; let the new pale lace-sleeved hands rise into view as you look down!
        float passAt = kiss ? RabbitHugTimeline.KISS_PASS_THROUGH_SEC : RabbitHugTimeline.HUG_PASS_THROUGH_SEC;
        float t = (elapsedTicks + event.getPartialTick()) / 20.0F;
        return active && t < passAt + 0.85F;
    }

    @Override
    public void camera(FirstPersonFrame frame, ViewportEvent.ComputeCameraAngles event) {
        if (!active) return;
        float t = (elapsedTicks + (float) event.getPartialTick()) / 20.0F;
        RabbitHugTimeline.Pose pose = RabbitHugTimeline.sample(t, kiss);
        float lookBlend = RabbitHugTimeline.smoothstep(0.0F, 0.60F, t);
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

        // 0. Real GPU double-vision & chromatic defocus (safe config-gated fallback if shaders disallow)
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
            // 1. Intimate rose-wine peripheral glow (softens into abyssal cold when GPU post is unavailable)
            if (pose.warmAlpha() > 0.01F && pose.blackoutAlpha() < 0.98F) {
                int a = Mth.clamp(Math.round(pose.warmAlpha() * 175.0F), 0, 175);
                int band = Math.max(28, height / 3);
                int color = kiss ? 0x9C3554 : 0x5A3A6E;
                gui.fillGradient(0, 0, width, band, (a << 24) | color, color);
                gui.fillGradient(0, height - band, width, height, color, (a << 24) | color);
            }

            if (!gpuPost && pose.blurStrength() > 0.05F && pose.blackoutAlpha() < 0.98F) {
                int haze = Mth.clamp(Math.round(pose.blurStrength() * 72.0F), 0, 96);
                gui.fill(0, 0, width, height, (haze << 24) | 0x100B1C);
            }

            // 2. Creeping capillary vein vignette (intimate pulse turning uncanny)
            if (pose.veinAlpha() > 0.01F && pose.blackoutAlpha() < 0.98F) {
                gui.flush();
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.setShaderColor(1.0F, 0.88F, 0.94F, Mth.clamp(pose.veinAlpha(), 0.0F, 0.85F));
                gui.blit(VEIN_VIGNETTE, 0, 0, 0, 0, width, height, width, height);
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            }

            gui.flush();

            // 3. Soft curved eyelids (tender half-shut during embrace/kiss, momentary flutter shut on pass-through)
            if (pose.eyelidClose() > 0.01F && pose.blackoutAlpha() < 0.98F) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.disableCull();
                drawCurvedEyelids(gui.pose().last().pose(), width, height, pose.eyelidClose());
            }

            // 4. Brief abyssal indigo-black fold at the exact instant of spatial overlap
            if (pose.blackoutAlpha() > 0.01F) {
                int ba = Mth.clamp(Math.round(pose.blackoutAlpha() * 255.0F), 0, 255);
                gui.fill(0, 0, width, height, (ba << 24) | 0x05030A);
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

    private static void drawCurvedEyelids(Matrix4f pose, int width, int height, float close) {
        close = Mth.clamp(close, 0.0F, 1.0F);
        float halfH = height * 0.5F;
        int segments = 64;
        float feather = Math.max(16.0F, height * (0.16F * (1.0F - close * 0.55F)));
        float arch = height * 0.11F * (1.0F - close * 0.80F);

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();

        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segments; i++) {
            float u = i / (float) segments;
            float x = u * width;
            float nx = u * 2.0F - 1.0F;
            float y = Mth.clamp(close * (halfH + 4.0F) + nx * nx * arch, 0.0F, height);
            buf.vertex(pose, x, 0.0F, 0.0F).color(5, 3, 10, 255).endVertex();
            buf.vertex(pose, x, y, 0.0F).color(5, 3, 10, 255).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());

        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segments; i++) {
            float u = i / (float) segments;
            float x = u * width;
            float nx = u * 2.0F - 1.0F;
            float y = Mth.clamp(height - (close * (halfH + 4.0F) + nx * nx * arch), 0.0F, height);
            buf.vertex(pose, x, y, 0.0F).color(5, 3, 10, 255).endVertex();
            buf.vertex(pose, x, height, 0.0F).color(5, 3, 10, 255).endVertex();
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
                buf.vertex(pose, x, y0, 0.0F).color(5, 3, 10, 235).endVertex();
                buf.vertex(pose, x, y1, 0.0F).color(5, 3, 10, 0).endVertex();
            }
            BufferUploader.drawWithShader(buf.end());

            buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
            for (int i = 0; i <= segments; i++) {
                float u = i / (float) segments;
                float x = u * width;
                float nx = u * 2.0F - 1.0F;
                float y1 = Mth.clamp(height - (close * (halfH + 4.0F) + nx * nx * arch), 0.0F, height);
                float y0 = Math.max(0.0F, y1 - feather);
                buf.vertex(pose, x, y0, 0.0F).color(5, 3, 10, 0).endVertex();
                buf.vertex(pose, x, y1, 0.0F).color(5, 3, 10, 235).endVertex();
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
        // Hide HUD cleanly during the embrace & stumble so nothing breaks immersion
        if (INSTANCE.active) {
            event.setCanceled(true);
        }
    }
}
