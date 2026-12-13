package dev.twilightwonderland.client.guillotine;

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
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderBlockScreenEffectEvent;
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
 * Pure first-person cinematic layer for the Final Castle guillotine.
 * Registered at FirstPersonController.SCENE_PRIORITY (200) so it cleanly preempts
 * hallucination overlays and medicine animations during the sequence.
 *
 * Uses an optional private {@link GuillotinePostEffect} GPU post-chain when vanilla rendering
 * is active, and automatically falls back to shader-safe 2D screen overlays (curved soft-edged
 * eyelids, dream haze, razor flash, and pure-black cut) whenever Iris/Oculus shaders are active
 * or cinematic post-processing is disabled.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class GuillotineCinematicClient implements FirstPersonLayer {
    private enum Mode { NONE, MAIN_SEQUENCE, WAKE_UP, QUICK_BLINK }

    public static final GuillotineCinematicClient INSTANCE = new GuillotineCinematicClient();

    private static final float[] STEP_CUES = {0.88F, 1.55F, 2.24F, 2.92F};
    private static final float[] HEARTBEAT_CUES = {0.42F, 1.65F, 2.95F, 4.05F, 4.92F};

    private Mode mode = Mode.NONE;
    private BlockPos corePos;
    private Direction facing = Direction.NORTH;
    private Vec3 startEye = Vec3.ZERO;
    private float startYaw;
    private float startPitch;
    private int elapsedTicks;
    private int playedSteps;
    private int playedBeats;
    private boolean playedClamp;
    private boolean playedLever;
    private boolean playedDrop;
    private boolean playedImpact;
    private boolean playedWakeBreath;
    private CameraType savedCameraType;
    private boolean savedHudHidden;
    private boolean capturedOptions;

    private GuillotineCinematicClient() {}

    public static boolean isActive() {
        return INSTANCE.mode != Mode.NONE;
    }

    public static boolean isControllingCamera() {
        return INSTANCE.mode == Mode.MAIN_SEQUENCE;
    }

    public static boolean isLockingInput() {
        return INSTANCE.mode == Mode.MAIN_SEQUENCE
                || (INSTANCE.mode == Mode.WAKE_UP && INSTANCE.elapsedTicks < 22);
    }

    public static void startFirstTime(BlockPos core, Direction facing, Vec3 startEye, float startYaw, float startPitch) {
        Minecraft mc = Minecraft.getInstance();
        if (!INSTANCE.capturedOptions) {
            INSTANCE.savedCameraType = mc.options.getCameraType();
            INSTANCE.savedHudHidden = mc.options.hideGui;
            INSTANCE.capturedOptions = true;
        }
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        INSTANCE.mode = Mode.MAIN_SEQUENCE;
        INSTANCE.corePos = core.immutable();
        INSTANCE.facing = facing;
        INSTANCE.startEye = startEye;
        INSTANCE.startYaw = startYaw;
        INSTANCE.startPitch = startPitch;
        INSTANCE.elapsedTicks = 0;
        INSTANCE.playedSteps = 0;
        INSTANCE.playedBeats = 0;
        INSTANCE.playedClamp = false;
        INSTANCE.playedLever = false;
        INSTANCE.playedDrop = false;
        INSTANCE.playedImpact = false;
        INSTANCE.playedWakeBreath = false;
        dev.twilightwonderland.client.audio.WonderlandAudioDirector.triggerVacuumSilence(120);
    }

    public static void beginOverworldWakeUp() {
        INSTANCE.mode = Mode.WAKE_UP;
        INSTANCE.elapsedTicks = 0;
        INSTANCE.playedWakeBreath = false;
    }

    public static void startQuickBlink() {
        INSTANCE.mode = Mode.QUICK_BLINK;
        INSTANCE.elapsedTicks = 0;
    }

    public static void abort() {
        INSTANCE.finishAndRestore();
    }

    private void finishAndRestore() {
        mode = Mode.NONE;
        elapsedTicks = 0;
        GuillotinePostEffect.release();
        if (capturedOptions) {
            Minecraft mc = Minecraft.getInstance();
            if (savedCameraType != null) {
                mc.options.setCameraType(savedCameraType);
            }
            mc.options.hideGui = savedHudHidden;
            capturedOptions = false;
            savedCameraType = null;
        }
    }

    public static Vec3 computeCameraWorldPos(float partialTick) {
        return INSTANCE.cameraWorldPos(partialTick);
    }

    private Vec3 cameraWorldPos(float partialTick) {
        if (corePos == null) return startEye;
        float t = (elapsedTicks + partialTick) / 20.0F;
        GuillotineCinematicTimeline.Pose pose = GuillotineCinematicTimeline.sampleMain(t);
        Vec3 target = localToWorld(corePos, facing, pose.localX(), pose.localY(), pose.localZ());
        // Blend smoothly from the player's actual interaction eye position over the first 0.75s
        float blend = GuillotineCinematicTimeline.smootherstep(0.0F, 0.75F, t);
        return startEye.lerp(target, blend);
    }

    private static Vec3 localToWorld(BlockPos core, Direction facing, double lx, double ly, double lz) {
        Direction right = facing.getClockWise();
        Direction back = facing.getOpposite();
        double cx = core.getX() + 0.5;
        double cy = core.getY();
        double cz = core.getZ() + 0.5;
        return new Vec3(
                cx + right.getStepX() * lx + back.getStepX() * lz,
                cy + ly,
                cz + right.getStepZ() * lx + back.getStepZ() * lz
        );
    }

    private static float targetForwardYaw(Direction facing) {
        // Looking along +Z (facing.getOpposite()): North-facing guillotine -> player looks South (0 deg)
        return facing.getOpposite().toYRot();
    }

    @Override
    public Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        if (mode == Mode.NONE) return Set.of();
        if (mode == Mode.QUICK_BLINK) {
            return EnumSet.of(FirstPersonChannel.OVERLAY, FirstPersonChannel.FOV);
        }
        return EnumSet.allOf(FirstPersonChannel.class);
    }

    @Override
    public void tick(FirstPersonFrame frame) {
        if (mode == Mode.NONE) return;
        elapsedTicks++;
        if (mode == Mode.MAIN_SEQUENCE) {
            // Hard safety timeout (11s) in case the server packet is lost
            if (elapsedTicks > 220) {
                finishAndRestore();
            } else {
                Minecraft mc = frame.minecraft();
                if (!mc.options.getCameraType().isFirstPerson()) {
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                }
            }
        } else if (mode == Mode.WAKE_UP) {
            if (elapsedTicks >= Math.ceil(GuillotineCinematicTimeline.WAKE_DURATION * 20.0F)) {
                finishAndRestore();
            }
        } else if (mode == Mode.QUICK_BLINK) {
            if (elapsedTicks >= Math.ceil(GuillotineCinematicTimeline.QUICK_BLINK_DURATION * 20.0F)) {
                mode = Mode.NONE;
                elapsedTicks = 0;
            }
        }
    }

    @Override
    public void audioTick(FirstPersonFrame frame, boolean ownsAudio) {
        if (!ownsAudio || mode == Mode.NONE) return;
        LocalPlayer player = frame.player();
        float t = elapsedTicks / 20.0F;
        if (mode == Mode.MAIN_SEQUENCE) {
            while (playedSteps < STEP_CUES.length && t >= STEP_CUES[playedSteps]) {
                player.playSound(playedSteps == 0 ? SoundEvents.STONE_STEP : SoundEvents.WOOD_STEP,
                        0.55F, 0.72F + playedSteps * 0.04F);
                playedSteps++;
            }
            while (playedBeats < HEARTBEAT_CUES.length && t >= HEARTBEAT_CUES[playedBeats]) {
                float vol = 0.72F + playedBeats * 0.08F;
                float pitch = Math.max(0.58F, 0.86F - playedBeats * 0.05F);
                player.playSound(SoundEvents.WARDEN_HEARTBEAT, vol, pitch);
                playedBeats++;
            }
            if (!playedClamp && t >= 4.20F) {
                playedClamp = true;
                player.playSound(SoundEvents.WOODEN_TRAPDOOR_CLOSE, 0.90F, 0.58F);
                player.playSound(SoundEvents.IRON_TRAPDOOR_CLOSE, 0.65F, 0.68F);
                player.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.30F, 0.55F);
            }
            if (!playedLever && t >= 5.15F) {
                playedLever = true;
                player.playSound(SoundEvents.TRIPWIRE_CLICK_ON, 0.85F, 0.62F);
                player.playSound(SoundEvents.IRON_TRAPDOOR_OPEN, 0.55F, 0.82F);
            }
            if (!playedDrop && t >= 5.32F) {
                playedDrop = true;
                player.playSound(SoundEvents.GRINDSTONE_USE, 0.85F, 1.35F);
                player.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.95F, 0.55F);
            }
            if (!playedImpact && t >= 5.62F) {
                playedImpact = true;
                player.playSound(SoundEvents.ANVIL_LAND, 0.52F, 0.45F);
                player.playSound(SoundEvents.WOODEN_TRAPDOOR_CLOSE, 0.95F, 0.48F);
            }
        } else if (mode == Mode.WAKE_UP) {
            if (!playedWakeBreath && t >= 0.55F) {
                playedWakeBreath = true;
                player.playSound(SoundEvents.PLAYER_BREATH, 0.65F, 0.78F);
                player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.35F, 0.82F);
            }
        }
    }

    @Override
    public boolean hands(FirstPersonFrame frame, RenderHandEvent event) {
        return mode == Mode.MAIN_SEQUENCE || mode == Mode.WAKE_UP;
    }

    @Override
    public void camera(FirstPersonFrame frame, ViewportEvent.ComputeCameraAngles event) {
        if (mode == Mode.NONE || mode == Mode.QUICK_BLINK) return;
        float t = (elapsedTicks + (float) event.getPartialTick()) / 20.0F;
        if (mode == Mode.MAIN_SEQUENCE) {
            GuillotineCinematicTimeline.Pose pose = GuillotineCinematicTimeline.sampleMain(t);
            float baseYaw = targetForwardYaw(facing);
            float blend = GuillotineCinematicTimeline.smootherstep(0.0F, 0.85F, t);
            float yawDelta = Mth.wrapDegrees(baseYaw + pose.yawOffsetDeg() - startYaw);
            event.setYaw(startYaw + yawDelta * blend);
            event.setPitch(Mth.clamp(Mth.lerp(blend, startPitch, pose.pitchDeg()), -85.0F, 85.0F));
            event.setRoll(pose.rollDeg());
        } else if (mode == Mode.WAKE_UP) {
            GuillotineCinematicTimeline.Pose pose = GuillotineCinematicTimeline.sampleWakeUp(t);
            event.setPitch(Mth.clamp(event.getPitch() + pose.pitchDeg(), -85.0F, 85.0F));
            event.setRoll(event.getRoll() + pose.rollDeg());
        }
    }

    @Override
    public void fov(FirstPersonFrame frame, ViewportEvent.ComputeFov event) {
        if (mode == Mode.NONE || !event.usedConfiguredFov()) return;
        float t = (elapsedTicks + (float) event.getPartialTick()) / 20.0F;
        GuillotineCinematicTimeline.Pose pose = sampleCurrent(t);
        event.setFOV(event.getFOV() * pose.fovScale());
    }

    @Override
    public void overlay(FirstPersonFrame frame, GuiGraphics gui) {
        if (mode == Mode.NONE) return;
        Minecraft mc = frame.minecraft();
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        float t = (elapsedTicks + frame.partialTick()) / 20.0F;
        GuillotineCinematicTimeline.Pose pose = sampleCurrent(t);

        // 0. Config-gated real GPU post-processing (Gaussian optical defocus + double-vision + chromatic aberration)
        boolean gpuPostApplied = false;
        if (pose.blurStrength() > 0.01F && pose.blackoutAlpha() < 0.99F) {
            gpuPostApplied = GuillotinePostEffect.apply(
                    mc, pose.blurStrength(), t, mode == Mode.WAKE_UP, frame.partialTick());
        }

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        try {
            // 1. Lightweight 2D optical haze/vignette (full fallback when GPU post-processing is off, subtle accent when on)
            if (pose.blurStrength() > 0.01F && pose.blackoutAlpha() < 0.99F && !gpuPostApplied) {
                drawDreamBlurAndVignette(gui, width, height, pose.blurStrength(), t);
            }

            // 2. Gentle morning waking haze drawn UNDER the parting eyelids so the lids stay deep pitch black
            if (mode == Mode.WAKE_UP && t > 0.42F && t < 1.65F && pose.blackoutAlpha() < 0.99F) {
                float haze = GuillotineCinematicTimeline.bell(t, 0.98F, 0.65F) * 0.24F;
                int ha = (int) (haze * 255);
                if (ha > 2) {
                    gui.fill(0, 0, width, height, (ha << 24) | 0xF0EAE0);
                }
            }

            gui.flush();

            // 3. Seamless GPU triangle-strip curved eyelids (re-enable blend after gui.flush() clears RenderType state!)
            if (pose.eyelidClose() > 0.01F && pose.blackoutAlpha() < 0.99F) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.disableCull();
                drawCurvedEyelids(gui.pose().last().pose(), width, height, pose.eyelidClose());
            }

            // 4. Razor cold silver-blue slash flash right before cut
            if (pose.flashAlpha() > 0.01F) {
                int fa = (int) (Mth.clamp(pose.flashAlpha(), 0.0F, 1.0F) * 240);
                gui.fill(0, 0, width, height, (fa << 24) | 0xE2EEFA);
            }

            // 5. Absolute blackout cut & Overworld wake-up fade (depth test disabled so Toasts never bleed through)
            if (pose.blackoutAlpha() > 0.01F) {
                int ba = (int) (Mth.clamp(pose.blackoutAlpha(), 0.0F, 1.0F) * 255);
                gui.fill(0, 0, width, height, (ba << 24));
            }
            gui.flush();
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        }
    }

    private GuillotineCinematicTimeline.Pose sampleCurrent(float t) {
        return switch (mode) {
            case MAIN_SEQUENCE -> GuillotineCinematicTimeline.sampleMain(t);
            case WAKE_UP -> GuillotineCinematicTimeline.sampleWakeUp(t);
            case QUICK_BLINK -> GuillotineCinematicTimeline.sampleQuickBlink(t);
            case NONE -> new GuillotineCinematicTimeline.Pose(0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0);
        };
    }

    /**
     * Multi-layered soft focus & drowsy peripheral vision veil.
     * Creates tangible out-of-focus / tunnel-vision haze that stays 100% safe under Iris/Oculus shaders.
     */
    private static void drawDreamBlurAndVignette(GuiGraphics gui, int width, int height, float strength, float t) {
        // Soft milky-dark out-of-focus atmospheric wash (simulates tearful/unfocused eyes)
        float pulse = 0.85F + 0.15F * Mth.sin(t * 2.6F);
        int hazeAlpha = Math.min(68, (int) (strength * 54 * pulse));
        if (hazeAlpha > 2) {
            gui.fill(0, 0, width, height, (hazeAlpha << 24) | 0x16121C);
        }

        // Deep concentric soft-edge tunnel vignette (smooth vertical gradients)
        int vBand = (int) (height * (0.24F + 0.16F * strength));
        float hBand = width * (0.20F + 0.12F * strength);
        int darkRim = (Math.min(205, (int) (strength * 190)) << 24) | 0x07050A;
        int darkMid = (Math.min(105, (int) (strength * 90)) << 24) | 0x140A12;
        int clear = 0x0007050A;

        gui.fillGradient(0, 0, width, vBand, darkRim, clear);
        gui.fillGradient(0, height - vBand, width, height, clear, darkRim);

        // Subtle crimson-indigo chromatic peripheral drift (disorienting dreamlike double-vision edge)
        int drift = (int) (Mth.sin(t * 1.85F) * 6.0F * strength);
        int chromaAlpha = Math.min(40, (int) (strength * 34));
        if (chromaAlpha > 2) {
            int bandH = Math.max(14, height / 6);
            gui.fillGradient(Math.max(0, drift), 0, Math.min(width, width + drift), bandH,
                    (chromaAlpha << 24) | 0x4A0C18, 0x004A0C18);
            gui.fillGradient(Math.max(0, -drift), height - bandH, Math.min(width, width - drift), height,
                    0x0018243A, (chromaAlpha << 24) | 0x18243A);
            gui.fillGradient(0, 0, width, vBand / 2, darkMid, 0x00140A12);
        }

        // Seamless GPU horizontal peripheral feathering (re-enable blend after gui.flush() clears RenderType state!)
        gui.flush();
        Matrix4f pose = gui.pose().last().pose();
        int edgeAlpha = Math.min(185, (int) (strength * 165));
        if (edgeAlpha > 2) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            drawHorizontalFadeQuad(pose, 0.0F, hBand, height, 10, 6, 12, edgeAlpha, 0);
            drawHorizontalFadeQuad(pose, width - hBand, width, height, 10, 6, 12, 0, edgeAlpha);
        }
    }

    private static void drawHorizontalFadeQuad(Matrix4f pose, float x0, float x1, float height,
                                               int r, int g, int b, int aLeft, int aRight) {
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        buf.vertex(pose, x0, 0.0F, 0.0F).color(r, g, b, aLeft).endVertex();
        buf.vertex(pose, x0, height, 0.0F).color(r, g, b, aLeft).endVertex();
        buf.vertex(pose, x1, 0.0F, 0.0F).color(r, g, b, aRight).endVertex();
        buf.vertex(pose, x1, height, 0.0F).color(r, g, b, aRight).endVertex();
        BufferUploader.drawWithShader(buf.end());
    }

    /**
     * Draws anatomically curved upper and lower eyelids using seamless GPU triangle strips
     * with soft feathered lash-shadow edges and zero column seams.
     */
    private static void drawCurvedEyelids(Matrix4f pose, int width, int height, float close) {
        close = Mth.clamp(close, 0.0F, 1.0F);
        float halfH = height * 0.5F;
        int segments = 96;
        float feather = Math.max(14.0F, height * (0.145F * (1.0F - close * 0.62F)));
        // Curvature flattens organically as upper and lower lids meet in the middle
        float arch = height * 0.115F * (1.0F - close * 0.84F);

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();

        // 1. Upper solid eyelid (pitch black #030205)
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segments; i++) {
            float u = i / (float) segments;
            float x = u * width;
            float nx = u * 2.0F - 1.0F;
            float y = Mth.clamp(close * (halfH + 4.0F) + nx * nx * arch, 0.0F, height);
            buf.vertex(pose, x, 0.0F, 0.0F).color(3, 2, 5, 255).endVertex();
            buf.vertex(pose, x, y, 0.0F).color(3, 2, 5, 255).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());

        // 2. Lower solid eyelid (pitch black #030205)
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segments; i++) {
            float u = i / (float) segments;
            float x = u * width;
            float nx = u * 2.0F - 1.0F;
            float y = Mth.clamp(height - (close * (halfH + 4.0F) + nx * nx * arch), 0.0F, height);
            buf.vertex(pose, x, y, 0.0F).color(3, 2, 5, 255).endVertex();
            buf.vertex(pose, x, height, 0.0F).color(3, 2, 5, 255).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());

        // 3. Soft feathered lash-shadow strips (only while lids are not fully shut)
        if (close < 0.99F) {
            buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
            for (int i = 0; i <= segments; i++) {
                float u = i / (float) segments;
                float x = u * width;
                float nx = u * 2.0F - 1.0F;
                float y0 = Mth.clamp(close * (halfH + 4.0F) + nx * nx * arch, 0.0F, height);
                float y1 = Math.min(height, y0 + feather);
                buf.vertex(pose, x, y0, 0.0F).color(3, 2, 5, 245).endVertex();
                buf.vertex(pose, x, y1, 0.0F).color(3, 2, 5, 0).endVertex();
            }
            BufferUploader.drawWithShader(buf.end());

            buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
            for (int i = 0; i <= segments; i++) {
                float u = i / (float) segments;
                float x = u * width;
                float nx = u * 2.0F - 1.0F;
                float y1 = Mth.clamp(height - (close * (halfH + 4.0F) + nx * nx * arch), 0.0F, height);
                float y0 = Math.max(0.0F, y1 - feather);
                buf.vertex(pose, x, y0, 0.0F).color(3, 2, 5, 0).endVertex();
                buf.vertex(pose, x, y1, 0.0F).color(3, 2, 5, 245).endVertex();
            }
            BufferUploader.drawWithShader(buf.end());
        }
    }

    @Override
    public void reset() {
        // Keep MAIN_SEQUENCE alive across the Overworld dimension-change packet so black screen never flickers!
        if (mode == Mode.MAIN_SEQUENCE) {
            return;
        }
        if (mode == Mode.WAKE_UP && elapsedTicks < 10) {
            return;
        }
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
        if (INSTANCE.mode == Mode.MAIN_SEQUENCE
                || (INSTANCE.mode == Mode.WAKE_UP && INSTANCE.elapsedTicks < 34)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBlockOverlay(RenderBlockScreenEffectEvent event) {
        if (INSTANCE.mode == Mode.MAIN_SEQUENCE) {
            event.setCanceled(true);
        }
    }
}
