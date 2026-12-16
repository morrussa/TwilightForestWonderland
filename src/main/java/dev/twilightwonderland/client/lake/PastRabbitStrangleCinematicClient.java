package dev.twilightwonderland.client.lake;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.audio.WonderlandAudioDirector;
import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.client.firstperson.FirstPersonItemRenderer;
import dev.twilightwonderland.client.firstperson.FirstPersonLayer;
import dev.twilightwonderland.client.guillotine.GuillotinePostEffect;
import dev.twilightwonderland.companion.PocketWatchSounds;
import dev.twilightwonderland.lake.PastRabbitEntity;
import dev.twilightwonderland.sound.WonderlandSounds;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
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
 * First-person vessel-hijack strangulation cinematic when the player, wearing White Rabbit's vessel,
 * offers any gentle interaction to the mute Past Rabbit (23:59).
 *
 * <p>Features zero jumpscares, strict non-clipping camera framing over her pinned face and stitched throat,
 * dual lace-sleeved first-person arm choreography via {@link FirstPersonItemRenderer#wrist} (automatically
 * rendered through {@code rabbit_messenger_maiden_arm.geo.json}), and unprompted anti-control resistance:
 * attempting to step back, jump, sneak, or wrench the mouse away briefly nudges the camera by 1.5°-3.2°
 * before a mechanical clockwork force snaps your gaze back onto her eyes and drives the hands deeper.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class PastRabbitStrangleCinematicClient implements FirstPersonLayer {
    public static final PastRabbitStrangleCinematicClient INSTANCE = new PastRabbitStrangleCinematicClient();

    private static final ResourceLocation VEIN_VIGNETTE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/hallucination/vein_vignette.png");

    private static final EnumSet<FirstPersonChannel> CHANNELS = EnumSet.of(
            FirstPersonChannel.CAMERA,
            FirstPersonChannel.FOV,
            FirstPersonChannel.HANDS,
            FirstPersonChannel.OVERLAY,
            FirstPersonChannel.AUDIO
    );

    private boolean active;
    private int entityId = -1;
    private int durationTicks = PastRabbitStrangleTimeline.DURATION_TICKS;
    private int elapsedTicks;
    private Vec3 startEye = Vec3.ZERO;
    private Vec3 anchorPos = Vec3.ZERO;
    private float faceYaw;
    private float startYaw;
    private float startPitch;
    private float lastComputedYaw;
    private float lastComputedPitch;
    private boolean orientationComputed;

    // Anti-control resistance state (zero UI prompts)
    private float struggleLevel;
    private float smoothedStruggle;
    private float deflectYaw;
    private float deflectPitch;
    private float lastTrackedPlayerYaw;
    private float lastTrackedPlayerPitch;
    private boolean keyResistBack;
    private float keyResistLateral;
    private int resistSoundCooldown;
    private int resistGiggleCooldown;

    // One-shot audio cue flags
    private boolean playedLock;
    private boolean playedImpact;
    private boolean playedPry;
    private boolean playedClampPeel;
    private boolean playedTug1;
    private boolean playedLaugh;
    private boolean playedTug2;
    private boolean playedSnap;
    private boolean playedRelease;
    private int nextPulseTick;
    private int nextBubbleTick;

    private CameraType savedCameraType;
    private boolean capturedCamera;

    private PastRabbitStrangleCinematicClient() {}

    public static boolean isActive() {
        return INSTANCE.active;
    }

    public static boolean isControllingCamera() {
        return INSTANCE.active;
    }

    public static boolean isLockingInput() {
        return INSTANCE.active;
    }

    public static boolean isForcePeeled() {
        if (!INSTANCE.active) return false;
        float t = INSTANCE.elapsedTicks / 20.0F;
        return PastRabbitStrangleTimeline.sample(t, INSTANCE.smoothedStruggle).forcePeeled();
    }

    public static void start(int entityId, Vec3 anchorPos, float faceYaw, int durationTicks) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;

        if (!INSTANCE.capturedCamera) {
            INSTANCE.savedCameraType = mc.options.getCameraType();
            INSTANCE.capturedCamera = true;
        }
        mc.options.setCameraType(CameraType.FIRST_PERSON);

        INSTANCE.active = true;
        INSTANCE.entityId = entityId;
        INSTANCE.anchorPos = anchorPos;
        INSTANCE.faceYaw = faceYaw;
        INSTANCE.durationTicks = Math.max(80, durationTicks);
        INSTANCE.elapsedTicks = 0;
        INSTANCE.startEye = player.getEyePosition(1.0F);
        INSTANCE.startYaw = player.getYRot();
        INSTANCE.startPitch = player.getXRot();
        INSTANCE.lastComputedYaw = INSTANCE.startYaw;
        INSTANCE.lastComputedPitch = INSTANCE.startPitch;
        INSTANCE.orientationComputed = false;

        INSTANCE.struggleLevel = 0.0F;
        INSTANCE.smoothedStruggle = 0.0F;
        INSTANCE.deflectYaw = 0.0F;
        INSTANCE.deflectPitch = 0.0F;
        INSTANCE.lastTrackedPlayerYaw = player.getYRot();
        INSTANCE.lastTrackedPlayerPitch = player.getXRot();
        INSTANCE.keyResistBack = false;
        INSTANCE.keyResistLateral = 0.0F;
        INSTANCE.resistSoundCooldown = 0;
        INSTANCE.resistGiggleCooldown = 0;

        INSTANCE.playedLock = false;
        INSTANCE.playedImpact = false;
        INSTANCE.playedPry = false;
        INSTANCE.playedClampPeel = false;
        INSTANCE.playedTug1 = false;
        INSTANCE.playedLaugh = false;
        INSTANCE.playedTug2 = false;
        INSTANCE.playedSnap = false;
        INSTANCE.playedRelease = false;
        INSTANCE.nextPulseTick = 62; // ~3.10s
        INSTANCE.nextBubbleTick = 46; // ~2.30s

        WonderlandAudioDirector.triggerVacuumSilence(INSTANCE.durationTicks + 20);
    }

    public static void abort() {
        INSTANCE.finishAndRestore();
    }

    private void finishAndRestore() {
        Minecraft mc = Minecraft.getInstance();
        if (active && orientationComputed && mc.player != null) {
            float syncPitch = Mth.clamp(lastComputedPitch, -65.0F, 65.0F);
            mc.player.setYRot(lastComputedYaw);
            mc.player.setXRot(syncPitch);
            mc.player.yRotO = lastComputedYaw;
            mc.player.xRotO = syncPitch;
        }
        active = false;
        entityId = -1;
        elapsedTicks = 0;
        orientationComputed = false;
        struggleLevel = 0.0F;
        smoothedStruggle = 0.0F;
        deflectYaw = 0.0F;
        deflectPitch = 0.0F;
        keyResistBack = false;
        keyResistLateral = 0.0F;
        GuillotinePostEffect.release();
        if (capturedCamera) {
            if (savedCameraType != null) {
                mc.options.setCameraType(savedCameraType);
            }
            capturedCamera = false;
            savedCameraType = null;
        }
    }

    public static Vec3 computeCameraWorldPos(float partialTick) {
        return INSTANCE.sampleCameraWorldPos(partialTick);
    }

    private Vec3 sampleCameraWorldPos(float partialTick) {
        float t = (elapsedTicks + partialTick) / 20.0F;
        PastRabbitStrangleTimeline.Pose pose = PastRabbitStrangleTimeline.sample(t, smoothedStruggle);
        Vec3 front = Vec3.directionFromRotation(0.0F, faceYaw);
        Vec3 rigPos = anchorPos.add(front.scale(pose.camForwardDist())).add(0.0D, pose.camHeight(), 0.0D);
        Vec3 base = startEye.lerp(rigPos, pose.approachBlend());

        // Subtle tactile micro-shudder during slam impact and anti-control resistance
        float shakeAmp = PastRabbitStrangleTimeline.bell(t, PastRabbitStrangleTimeline.BEAT1_IMPACT_SEC, 0.16F) * 0.026F
                + pose.gripTremor() * 1.15F;
        if (shakeAmp > 0.001F) {
            double phase = (elapsedTicks + partialTick) * 2.4D;
            base = base.add(Math.cos(phase) * shakeAmp, Math.sin(phase * 1.3D) * shakeAmp * 0.6D, Math.sin(phase * 0.9D) * shakeAmp);
        }

        // Wall/ceiling safety clamp so tight Sanctum alcoves never clip inside a solid block
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            BlockPos bp = BlockPos.containing(base);
            if (mc.level.getBlockState(bp).isSuffocating(mc.level, bp)) {
                Vec3 safeRef = anchorPos.add(0.0D, 0.68D, 0.0D);
                base = base.lerp(safeRef, 0.35D);
            }
        }
        return base;
    }

    @Override
    public Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        return active ? CHANNELS : Set.of();
    }

    @Override
    public void tick(FirstPersonFrame frame) {
        if (!active) return;
        Minecraft mc = frame.minecraft();
        LocalPlayer player = frame.player();
        if (!player.isAlive() || player.isSpectator()) {
            finishAndRestore();
            return;
        }

        elapsedTicks++;
        if (elapsedTicks >= durationTicks || elapsedTicks > durationTicks + 24) {
            finishAndRestore();
            return;
        }
        if (!mc.options.getCameraType().isFirstPerson()) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }

        // Keep anchor synced to live entity while she is still present on the wet tiles
        if (mc.level != null && entityId >= 0) {
            Entity e = mc.level.getEntity(entityId);
            if (e instanceof PastRabbitEntity rabbit && rabbit.isAlive()) {
                anchorPos = rabbit.position();
            }
        }

        if (resistSoundCooldown > 0) resistSoundCooldown--;
        if (resistGiggleCooldown > 0) resistGiggleCooldown--;

        float t = elapsedTicks / 20.0F;
        PastRabbitStrangleTimeline.Pose pose = PastRabbitStrangleTimeline.sample(t, smoothedStruggle);

        // Measure player mouse-yank & movement resistance attempts during the choke window
        float dYaw = Mth.wrapDegrees(player.getYRot() - lastTrackedPlayerYaw);
        float dPitch = player.getXRot() - lastTrackedPlayerPitch;
        lastTrackedPlayerYaw = player.getYRot();
        lastTrackedPlayerPitch = player.getXRot();

        // Cold mechanical spring-back drags any deflection brutally back onto her eyes
        deflectYaw *= 0.46F;
        deflectPitch *= 0.46F;
        if (Math.abs(deflectYaw) < 0.04F) deflectYaw = 0.0F;
        if (Math.abs(deflectPitch) < 0.04F) deflectPitch = 0.0F;

        if (pose.struggleWindow()) {
            boolean mousePulled = Math.abs(dYaw) > 1.8F || Math.abs(dPitch) > 1.4F;
            boolean keyPulled = keyResistBack || Math.abs(keyResistLateral) > 0.1F;
            if (mousePulled || keyPulled) {
                float pullYaw = mousePulled
                        ? Mth.clamp(dYaw * 0.28F, -3.1F, 3.1F)
                        : Mth.clamp(keyResistLateral * 2.1F, -2.4F, 2.4F);
                float pullPitch = mousePulled
                        ? Mth.clamp(dPitch * 0.25F, -2.6F, 2.2F)
                        : (keyResistBack ? -2.2F : 0.0F);
                deflectYaw = Mth.clamp(deflectYaw + pullYaw, -3.2F, 3.2F);
                deflectPitch = Mth.clamp(deflectPitch + pullPitch, -2.8F, 2.2F);
                struggleLevel = Math.min(1.0F, struggleLevel + (mousePulled ? 0.16F : 0.11F));
                playResistanceFeedback(player);
            } else {
                struggleLevel = Math.max(0.0F, struggleLevel * 0.968F - 0.004F);
            }
        } else {
            struggleLevel = Math.max(0.0F, struggleLevel * 0.88F - 0.015F);
        }

        keyResistBack = false;
        keyResistLateral = 0.0F;
        smoothedStruggle = Mth.lerp(0.28F, smoothedStruggle, struggleLevel);
    }

    private void playResistanceFeedback(LocalPlayer player) {
        if (resistSoundCooldown > 0) return;
        resistSoundCooldown = 8;

        SoundEvent tickSound = PocketWatchSounds.TICK.isPresent()
                ? PocketWatchSounds.TICK.get() : SoundEvents.UI_BUTTON_CLICK.value();
        SoundEvent chestPulse = WonderlandSounds.CHEST_CLOCK_PULSE.isPresent()
                ? WonderlandSounds.CHEST_CLOCK_PULSE.get() : SoundEvents.WARDEN_HEARTBEAT;
        SoundEvent breath = WonderlandSounds.RABBIT_BREATH.isPresent()
                ? WonderlandSounds.RABBIT_BREATH.get() : SoundEvents.PLAYER_BREATH;

        player.playSound(tickSound, 0.52F, 0.62F + struggleLevel * 0.18F);
        player.playSound(chestPulse, 0.64F + struggleLevel * 0.24F, 0.92F + struggleLevel * 0.16F);
        player.playSound(breath, 0.44F + struggleLevel * 0.22F, 0.96F + struggleLevel * 0.08F);

        if (struggleLevel >= 0.55F && resistGiggleCooldown <= 0 && WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()) {
            resistGiggleCooldown = 26;
            player.playSound(WonderlandSounds.RABBIT_GIGGLE_EERIE.get(), 0.34F, 0.96F);
        }
    }

    @Override
    public void audioTick(FirstPersonFrame frame, boolean ownsAudio) {
        if (!ownsAudio || !active) return;
        LocalPlayer player = frame.player();
        float t = elapsedTicks / 20.0F;

        SoundEvent lockSound = PocketWatchSounds.LOCK.isPresent()
                ? PocketWatchSounds.LOCK.get() : SoundEvents.IRON_TRAPDOOR_CLOSE;
        SoundEvent heartbeat = WonderlandSounds.HEARTBEAT_CLOSE.isPresent()
                ? WonderlandSounds.HEARTBEAT_CLOSE.get() : SoundEvents.WARDEN_HEARTBEAT;
        SoundEvent chestPulse = WonderlandSounds.CHEST_CLOCK_PULSE.isPresent()
                ? WonderlandSounds.CHEST_CLOCK_PULSE.get() : SoundEvents.WARDEN_HEARTBEAT;
        SoundEvent squelch = WonderlandSounds.WET_SQUELCH.isPresent()
                ? WonderlandSounds.WET_SQUELCH.get() : SoundEvents.SLIME_SQUISH;
        SoundEvent fleshTug = WonderlandSounds.FLESH_TUG.isPresent()
                ? WonderlandSounds.FLESH_TUG.get() : SoundEvents.HONEY_BLOCK_SLIDE;
        SoundEvent fleshRip = WonderlandSounds.FLESH_RIP.isPresent()
                ? WonderlandSounds.FLESH_RIP.get() : SoundEvents.TURTLE_EGG_CRACK;
        SoundEvent breath = WonderlandSounds.RABBIT_BREATH.isPresent()
                ? WonderlandSounds.RABBIT_BREATH.get() : SoundEvents.PLAYER_BREATH;
        SoundEvent giggle = WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()
                ? WonderlandSounds.RABBIT_GIGGLE_EERIE.get() : SoundEvents.AMETHYST_BLOCK_CHIME;

        // Beat 0: Clockwork lock seizes the extended hand
        if (!playedLock && t >= PastRabbitStrangleTimeline.BEAT0_LOCK_SEC) {
            playedLock = true;
            player.playSound(lockSound, 0.88F, 0.68F);
            player.playSound(heartbeat, 0.72F, 0.90F);
        }

        // Beat 1: Slamming her flat onto the wet Ward-115 porcelain tiles
        if (!playedImpact && t >= PastRabbitStrangleTimeline.BEAT1_IMPACT_SEC) {
            playedImpact = true;
            player.playSound(squelch, 0.72F, 0.66F);
            player.playSound(SoundEvents.GENERIC_SPLASH, 0.56F, 0.56F);
            player.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.52F, 0.68F);
        }

        // Beat 2: Prying apart her throat-guarding forearms & clamping onto stitched neck (peel reveal)
        if (!playedPry && t >= PastRabbitStrangleTimeline.BEAT2_GRIP_SEC + 0.12F) {
            playedPry = true;
            player.playSound(fleshTug, 0.52F, 0.86F);
            player.playSound(squelch, 0.44F, 0.76F);
        }
        if (!playedClampPeel && t >= PastRabbitStrangleTimeline.BEAT2_PEEL_SEC) {
            playedClampPeel = true;
            player.playSound(fleshTug, 0.64F, 0.74F);
            player.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.50F, 0.62F);
        }

        // Beat 3: Relentless suffocation — accelerating chest clockwork, trapped throat bubbles, ear-close giggle
        if (t >= PastRabbitStrangleTimeline.BEAT3_CHOKE_SEC && t < PastRabbitStrangleTimeline.BEAT3_SNAP_SEC) {
            if (elapsedTicks >= nextPulseTick) {
                float prog = Mth.clamp((t - PastRabbitStrangleTimeline.BEAT3_CHOKE_SEC) / 3.8F, 0.0F, 1.0F);
                int interval = Math.max(7, Math.round(Mth.lerp(prog, 14.0F, 9.0F) - smoothedStruggle * 3.0F));
                nextPulseTick = elapsedTicks + interval;
                player.playSound(chestPulse, 0.68F + prog * 0.24F, 0.86F + prog * 0.14F + smoothedStruggle * 0.10F);
            }
            if (elapsedTicks >= nextBubbleTick) {
                boolean fading = t >= 5.2F;
                nextBubbleTick = elapsedTicks + (fading ? 15 : 9);
                player.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, fading ? 0.28F : 0.42F, fading ? 0.58F : 0.70F);
            }
        }
        if (!playedTug1 && t >= 3.85F) {
            playedTug1 = true;
            player.playSound(fleshTug, 0.42F, 0.78F);
        }
        if (!playedLaugh && t >= PastRabbitStrangleTimeline.BEAT3_LAUGH_SEC) {
            playedLaugh = true;
            player.playSound(breath, 0.70F, 0.98F);
            player.playSound(giggle, 0.44F, 0.94F);
        }
        if (!playedTug2 && t >= 5.85F) {
            playedTug2 = true;
            player.playSound(fleshTug, 0.38F, 0.70F);
        }

        // 6.90s: Dull muffled suture/cartilage snap & final surge of bubbles
        if (!playedSnap && t >= PastRabbitStrangleTimeline.BEAT3_SNAP_SEC) {
            playedSnap = true;
            player.playSound(fleshRip, 0.60F, 0.74F);
            player.playSound(SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 0.62F, 0.66F);
        }

        // Beat 4 (8.40s): Barely audible tinnitus & water stillness as lace-sleeved hands withdraw gracefully
        if (!playedRelease && t >= PastRabbitStrangleTimeline.BEAT4_RELEASE_SEC) {
            playedRelease = true;
            if (WonderlandSounds.TINNITUS_RING.isPresent()) {
                player.playSound(WonderlandSounds.TINNITUS_RING.get(), 0.20F, 1.04F);
            }
            player.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.26F, 0.82F);
        }
    }

    @Override
    public boolean hands(FirstPersonFrame frame, RenderHandEvent event) {
        if (!active) return false;
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return true;
        }
        LocalPlayer player = frame.player();
        if (player.isInvisible()
                || !(frame.minecraft().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer)) {
            return true;
        }

        float pt = event.getPartialTick();
        float t = (elapsedTicks + pt) / 20.0F;
        PastRabbitStrangleTimeline.Pose pose = PastRabbitStrangleTimeline.sample(t, smoothedStruggle);

        float amp = pose.gripTremor();
        float time = elapsedTicks + pt;
        float tremX = Mth.sin(time * 3.1F) * amp;
        float tremY = Mth.cos(time * 3.7F) * amp;

        PoseStack stack = event.getPoseStack();
        drawArm(stack, event, player, HumanoidArm.LEFT, pose.leftArm(), tremX, tremY);
        drawArm(stack, event, player, HumanoidArm.RIGHT, pose.rightArm(), -tremX, -tremY);
        return true;
    }

    private static void drawArm(
            PoseStack pose,
            RenderHandEvent event,
            LocalPlayer player,
            HumanoidArm arm,
            PastRabbitStrangleTimeline.ArmPose armPose,
            float tremX,
            float tremY) {
        pose.pushPose();
        try {
            pose.translate(armPose.x() + tremX, armPose.y() + tremY, armPose.z());
            pose.mulPose(Axis.ZP.rotationDegrees(armPose.rotZDeg()));
            pose.mulPose(Axis.XP.rotationDegrees(armPose.rotXDeg()));
            pose.mulPose(Axis.YP.rotationDegrees(armPose.rotYDeg()));
            FirstPersonItemRenderer.wrist(pose, event, player, arm);
        } finally {
            pose.popPose();
        }
    }

    @Override
    public void camera(FirstPersonFrame frame, ViewportEvent.ComputeCameraAngles event) {
        if (!active) return;
        float pt = (float) event.getPartialTick();
        float t = (elapsedTicks + pt) / 20.0F;
        PastRabbitStrangleTimeline.Pose pose = PastRabbitStrangleTimeline.sample(t, smoothedStruggle);

        Vec3 camPos = sampleCameraWorldPos(pt);
        Vec3 front = Vec3.directionFromRotation(0.0F, faceYaw);
        Vec3 lookTarget = anchorPos.add(front.scale(pose.lookForwardOffset())).add(0.0D, pose.lookHeight(), 0.0D);
        Vec3 dir = lookTarget.subtract(camPos);
        double horiz = Math.max(1.0E-4D, Math.hypot(dir.x, dir.z));
        float desiredYaw = (float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90.0F;
        float desiredPitch = (float) (-(Mth.atan2(dir.y, horiz) * Mth.RAD_TO_DEG));

        float lookBlend = PastRabbitStrangleTimeline.smoothstep(0.0F, 0.55F, t);
        float yawDelta = Mth.wrapDegrees(desiredYaw - startYaw);
        float finalYaw = startYaw + yawDelta * lookBlend + deflectYaw;
        float finalPitch = Mth.clamp(Mth.lerp(lookBlend, startPitch, desiredPitch) + deflectPitch, -84.0F, 84.0F);

        lastComputedYaw = finalYaw;
        lastComputedPitch = finalPitch;
        orientationComputed = true;

        event.setYaw(finalYaw);
        event.setPitch(finalPitch);
        event.setRoll(pose.rollDeg());
    }

    @Override
    public void fov(FirstPersonFrame frame, ViewportEvent.ComputeFov event) {
        if (!active || !event.usedConfiguredFov()) return;
        float t = (elapsedTicks + (float) event.getPartialTick()) / 20.0F;
        PastRabbitStrangleTimeline.Pose pose = PastRabbitStrangleTimeline.sample(t, smoothedStruggle);
        event.setFOV(event.getFOV() * pose.fovScale());
    }

    @Override
    public void overlay(FirstPersonFrame frame, GuiGraphics gui) {
        if (!active) return;
        Minecraft mc = frame.minecraft();
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        float t = (elapsedTicks + frame.partialTick()) / 20.0F;
        PastRabbitStrangleTimeline.Pose pose = PastRabbitStrangleTimeline.sample(t, smoothedStruggle);

        boolean gpuPost = false;
        if (pose.blurStrength() > 0.01F) {
            gpuPost = GuillotinePostEffect.apply(mc, pose.blurStrength(), t, false, frame.partialTick());
        }

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        try {
            Matrix4f mat = gui.pose().last().pose();

            // 1. Cold abyssal underwater vignette pressing inward from top and bottom
            if (pose.vignetteDarkAlpha() > 0.01F) {
                int a = Mth.clamp(Math.round(pose.vignetteDarkAlpha() * 215.0F), 0, 220);
                int band = Math.max(36, height / 2 - height / 12);
                gui.fillGradient(0, 0, width, band, (a << 24) | 0x061018, 0x061018);
                gui.fillGradient(0, height - band, width, height, 0x061018, (a << 24) | 0x061018);
            }

            if (!gpuPost && pose.blurStrength() > 0.06F) {
                int haze = Mth.clamp(Math.round(pose.blurStrength() * 64.0F), 0, 96);
                gui.fill(0, 0, width, height, (haze << 24) | 0x0B0814);
            }

            // 2. Subtle 0.30s crimson-black water-ripple flicker right as her fairytale blush peels away
            if (pose.peelFlickerAlpha() > 0.02F) {
                float ripple = 0.72F + 0.28F * Mth.sin(t * 48.0F);
                int washA = Mth.clamp(Math.round(pose.peelFlickerAlpha() * ripple * 128.0F), 0, 145);
                gui.fill(0, 0, width, height, (washA << 24) | 0x1A040A);
                int edgeA = Mth.clamp(Math.round(pose.peelFlickerAlpha() * 190.0F), 0, 210);
                int edgeBand = Math.max(24, height / 4);
                gui.fillGradient(0, 0, width, edgeBand, (edgeA << 24) | 0x4E0614, 0x4E0614);
                gui.fillGradient(0, height - edgeBand, width, height, 0x4E0614, (edgeA << 24) | 0x4E0614);
            }

            // 3. Creeping crimson capillary veins intensifying with every heartbeat & failed struggle
            if (pose.veinAlpha() > 0.01F) {
                gui.flush();
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                float veinBoost = Mth.clamp(pose.veinAlpha() * (0.86F + 0.22F * pose.pulseShock()), 0.0F, 0.96F);
                RenderSystem.setShaderColor(0.96F, 0.42F, 0.52F, veinBoost);
                gui.blit(VEIN_VIGNETTE, 0, 0, 0, 0, width, height, width, height);
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            }

            gui.flush();

            // 4. Peripheral crimson heartbeat pressure halo
            if (pose.pulseShock() > 0.04F) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.disableCull();
                float cx = width * 0.5F;
                float cy = height * 0.5F;
                float maxR = (float) Math.hypot(cx, cy);
                float innerR = maxR * Mth.lerp(pose.pulseShock(), 0.76F, 0.48F);
                int outerA = Mth.clamp(Math.round(pose.pulseShock() * 125.0F), 0, 140);
                drawFeatheredRing(mat, cx, cy, innerR, maxR * 1.06F, 64, 118, 10, 28, 0, outerA);
            }

            // 5. Ghostly peripheral 00:00 dark-crimson dial phantom (wide radius so her face stays crisp in center!)
            if (pose.clockAlpha() > 0.02F) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.disableCull();
                drawPeripheralZeroClock(mat, width, height, t, pose.clockAlpha(), smoothedStruggle);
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

    private static void drawPeripheralZeroClock(
            Matrix4f pose, int width, int height, float t, float alpha, float struggle) {
        float cx = width * 0.5F;
        float cy = height * 0.5F;
        float minDim = Math.min(width, height);
        // Large framing dial around the outer perimeter so her face and stitched throat remain completely clear
        float radius = minDim * Mth.lerp(struggle, 0.44F, 0.39F);
        float thick = Math.max(1.1F, minDim * 0.0032F);
        int ringA = Mth.clamp(Math.round(alpha * 92.0F), 0, 130);
        int markA = Mth.clamp(Math.round(alpha * 110.0F), 0, 150);

        drawRing(pose, cx, cy, radius - thick, radius + thick, 72, 168, 22, 48, ringA);
        drawRing(pose, cx, cy, radius * 0.92F - thick * 0.5F, radius * 0.92F + thick * 0.5F, 64, 212, 174, 116, ringA / 2);

        for (int i = 0; i < 12; i++) {
            float ang = -Mth.HALF_PI + (i / 12.0F) * Mth.TWO_PI;
            boolean zeroMark = (i == 0);
            float inner = radius * (zeroMark ? 0.78F : 0.88F);
            float outer = radius * (zeroMark ? 1.06F : 0.98F);
            float w = zeroMark ? thick * 1.9F : thick * 0.85F;
            drawOrientedBar(pose, cx, cy, ang, inner, outer, w,
                    zeroMark ? 226 : 168, zeroMark ? 38 : 26, zeroMark ? 66 : 48, markA);
        }

        // Both hands locked dead onto 00:00 at the top perimeter (jittering slightly when player resists)
        float jitter = struggle * 0.045F * Mth.sin(t * 34.0F);
        drawOrientedBar(pose, cx, cy, -Mth.HALF_PI + jitter, radius * 0.62F, radius * 0.94F, thick * 1.25F, 212, 174, 116, markA);
        drawOrientedBar(pose, cx, cy, -Mth.HALF_PI - jitter * 0.5F, radius * 0.70F, radius * 0.98F, thick * 1.65F, 198, 24, 52, markA);
    }

    private static void drawFeatheredRing(
            Matrix4f pose, float cx, float cy, float innerR, float outerR, int segs,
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

    private static void drawRing(
            Matrix4f pose, float cx, float cy, float innerR, float outerR, int segs,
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

    private static void drawOrientedBar(
            Matrix4f pose, float cx, float cy, float ang, float r0, float r1, float halfWidth,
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
        // Capture futile attempts to pull away BEFORE neutralizing player movement!
        if (input.down || input.jumping || input.shiftKeyDown) {
            INSTANCE.keyResistBack = true;
        }
        if (input.left) {
            INSTANCE.keyResistLateral = -1.0F;
        } else if (input.right) {
            INSTANCE.keyResistLateral = 1.0F;
        }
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
        if (INSTANCE.active) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBlockOverlay(RenderBlockScreenEffectEvent event) {
        if (INSTANCE.active) {
            event.setCanceled(true);
        }
    }
}
