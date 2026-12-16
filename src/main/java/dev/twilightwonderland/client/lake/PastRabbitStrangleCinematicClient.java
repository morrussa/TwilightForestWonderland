package dev.twilightwonderland.client.lake;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.audio.WonderlandAudioDirector;
import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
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
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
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
 * <p>Balances uncanny dark-fairytale intimacy with body-hijack dread:
 * articulated curved lace-sleeved arms ({@link PastRabbitStrangleArms}) frame her cheek and stitched
 * throat without blocking her face; languid half-closed eyelid framing and a warm rose-wine flush
 * evoke the vessel savoring the embrace through your own eyes; and futile attempts to pull away
 * momentarily deflect the camera before clockwork force drags your gaze back onto her eyes and
 * tightens both hands further.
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
    private boolean playedStep1;
    private boolean playedStep2;
    private boolean playedRetreat1;
    private boolean playedRetreat2;
    private boolean playedCornered;
    private boolean playedCaress;
    private boolean playedTouch;
    private boolean playedJawSlide;
    private boolean playedLock;
    private boolean playedPinImpact;
    private boolean playedPeel;
    private boolean playedWhisper;
    private boolean playedWeaken;
    private boolean playedArch;
    private boolean playedDead;
    private boolean playedLingerCaress;
    private boolean playedRelease;
    private boolean playedHandsTick;
    private int nextPulseTick;
    private int nextBreathTick;
    private int nextBubbleTick;
    private int nextFightTick;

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

    /** Current warm flush intensity (0..1) so {@link PastRabbitRenderer} can softly warm her cheeks while alive. */
    public static float currentBlushWarmth() {
        if (!INSTANCE.active) return 0.0F;
        float t = INSTANCE.elapsedTicks / 20.0F;
        return PastRabbitStrangleTimeline.sample(t, INSTANCE.smoothedStruggle).blushWarmth();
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

        INSTANCE.playedStep1 = false;
        INSTANCE.playedStep2 = false;
        INSTANCE.playedRetreat1 = false;
        INSTANCE.playedRetreat2 = false;
        INSTANCE.playedCornered = false;
        INSTANCE.playedCaress = false;
        INSTANCE.playedTouch = false;
        INSTANCE.playedJawSlide = false;
        INSTANCE.playedLock = false;
        INSTANCE.playedPinImpact = false;
        INSTANCE.playedPeel = false;
        INSTANCE.playedWhisper = false;
        INSTANCE.playedWeaken = false;
        INSTANCE.playedArch = false;
        INSTANCE.playedDead = false;
        INSTANCE.playedLingerCaress = false;
        INSTANCE.playedRelease = false;
        INSTANCE.playedHandsTick = false;
        INSTANCE.nextPulseTick = Math.round(PastRabbitStrangleTimeline.BEAT2_STRUGGLE_PEAK_SEC * 20.0F);
        INSTANCE.nextBreathTick = Math.round((PastRabbitStrangleTimeline.BEAT3_SUFFOCATE_SEC + 0.30F) * 20.0F);
        INSTANCE.nextBubbleTick = Math.round((PastRabbitStrangleTimeline.BEAT1_PIN_IMPACT_SEC + 0.20F) * 20.0F);
        INSTANCE.nextFightTick = Math.round((PastRabbitStrangleTimeline.BEAT1_PIN_IMPACT_SEC + 0.25F) * 20.0F);

        WonderlandAudioDirector.triggerVacuumSilence(INSTANCE.durationTicks + 24);
    }

    public static void abort() {
        INSTANCE.finishAndRestore();
    }

    private void finishAndRestore() {
        Minecraft mc = Minecraft.getInstance();
        if (active && orientationComputed && mc.player != null) {
            float syncPitch = Mth.clamp(lastComputedPitch, -72.0F, 72.0F);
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
        // Viewer-right axis when looking along -front (facing Past Rabbit): front x up = (front.z, 0, -front.x)
        Vec3 viewerRight = new Vec3(front.z, 0.0D, -front.x);
        Vec3 rigPos = anchorPos
                .add(front.scale(pose.camForwardDist()))
                .add(viewerRight.scale(pose.camSideOffset()))
                .add(0.0D, pose.camHeight(), 0.0D);
        Vec3 base = startEye.lerp(rigPos, pose.approachBlend());

        // Tactile micro-tremor during clockwork resistance and final arch
        float shakeAmp = pose.gripTremor() * 0.95F;
        if (shakeAmp > 0.001F) {
            double phase = (elapsedTicks + partialTick) * 2.1D;
            base = base.add(
                    Math.cos(phase) * shakeAmp,
                    Math.sin(phase * 1.3D) * shakeAmp * 0.55D,
                    Math.sin(phase * 0.85D) * shakeAmp);
        }

        // Wall/ceiling safety clamp so tight Sanctum alcoves never clip inside a solid block
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            BlockPos bp = BlockPos.containing(base);
            if (mc.level.getBlockState(bp).isSuffocating(mc.level, bp)) {
                Vec3 safeRef = anchorPos.add(0.0D, 0.72D, 0.0D);
                base = base.lerp(safeRef, 0.35D);
            }
        }
        return base;
    }

    private Vec3 sampleLookTarget(PastRabbitStrangleTimeline.Pose pose) {
        Vec3 front = Vec3.directionFromRotation(0.0F, faceYaw);
        Vec3 viewerRight = new Vec3(front.z, 0.0D, -front.x);
        return anchorPos
                .add(front.scale(pose.lookForwardOffset()))
                .add(viewerRight.scale(pose.lookSideOffset()))
                .add(0.0D, pose.lookHeight(), 0.0D);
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

        // Measure futile mouse-yank & movement resistance attempts during the choke window
        float dYaw = Mth.wrapDegrees(player.getYRot() - lastTrackedPlayerYaw);
        float dPitch = player.getXRot() - lastTrackedPlayerPitch;
        lastTrackedPlayerYaw = player.getYRot();
        lastTrackedPlayerPitch = player.getXRot();

        // Smooth yet relentless clockwork pull snaps your eyes back onto her face
        deflectYaw *= 0.48F;
        deflectPitch *= 0.48F;
        if (Math.abs(deflectYaw) < 0.04F) deflectYaw = 0.0F;
        if (Math.abs(deflectPitch) < 0.04F) deflectPitch = 0.0F;

        if (pose.struggleWindow()) {
            boolean mousePulled = Math.abs(dYaw) > 1.8F || Math.abs(dPitch) > 1.4F;
            boolean keyPulled = keyResistBack || Math.abs(keyResistLateral) > 0.1F;
            if (mousePulled || keyPulled) {
                float pullYaw = mousePulled
                        ? Mth.clamp(dYaw * 0.30F, -3.4F, 3.4F)
                        : Mth.clamp(keyResistLateral * 2.2F, -2.5F, 2.5F);
                float pullPitch = mousePulled
                        ? Mth.clamp(dPitch * 0.26F, -2.8F, 2.2F)
                        : (keyResistBack ? -2.3F : 0.0F);
                deflectYaw = Mth.clamp(deflectYaw + pullYaw, -3.6F, 3.6F);
                deflectPitch = Mth.clamp(deflectPitch + pullPitch, -3.0F, 2.2F);
                struggleLevel = Math.min(1.0F, struggleLevel + (mousePulled ? 0.16F : 0.12F));
                playResistanceFeedback(player);
            } else {
                struggleLevel = Math.max(0.0F, struggleLevel * 0.968F - 0.004F);
            }
        } else {
            struggleLevel = Math.max(0.0F, struggleLevel * 0.88F - 0.015F);
        }

        keyResistBack = false;
        keyResistLateral = 0.0F;
        smoothedStruggle = Mth.lerp(0.26F, smoothedStruggle, struggleLevel);
    }

    private void playResistanceFeedback(LocalPlayer player) {
        if (resistSoundCooldown > 0) return;
        resistSoundCooldown = 9;

        SoundEvent tickSound = PocketWatchSounds.TICK.isPresent()
                ? PocketWatchSounds.TICK.get() : SoundEvents.UI_BUTTON_CLICK.value();
        SoundEvent chestPulse = WonderlandSounds.CHEST_CLOCK_PULSE.isPresent()
                ? WonderlandSounds.CHEST_CLOCK_PULSE.get() : SoundEvents.WARDEN_HEARTBEAT;
        SoundEvent breath = WonderlandSounds.RABBIT_BREATH.isPresent()
                ? WonderlandSounds.RABBIT_BREATH.get() : SoundEvents.PLAYER_BREATH;

        player.playSound(tickSound, 0.48F, 0.64F + struggleLevel * 0.16F);
        player.playSound(chestPulse, 0.62F + struggleLevel * 0.24F, 0.90F + struggleLevel * 0.14F);
        player.playSound(breath, 0.46F + struggleLevel * 0.22F, 0.94F + struggleLevel * 0.08F);

        if (struggleLevel >= 0.52F && resistGiggleCooldown <= 0 && WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()) {
            resistGiggleCooldown = 28;
            player.playSound(WonderlandSounds.RABBIT_GIGGLE_EERIE.get(), 0.30F, 0.92F);
        }
    }

    @Override
    public void audioTick(FirstPersonFrame frame, boolean ownsAudio) {
        if (!ownsAudio || !active) return;
        LocalPlayer player = frame.player();
        float t = elapsedTicks / 20.0F;

        SoundEvent lockSound = PocketWatchSounds.LOCK.isPresent()
                ? PocketWatchSounds.LOCK.get() : SoundEvents.IRON_TRAPDOOR_CLOSE;
        SoundEvent tickSound = PocketWatchSounds.TICK.isPresent()
                ? PocketWatchSounds.TICK.get() : SoundEvents.UI_BUTTON_CLICK.value();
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
        SoundEvent fleshSquirm = WonderlandSounds.FLESH_SQUIRM.isPresent()
                ? WonderlandSounds.FLESH_SQUIRM.get() : SoundEvents.SLIME_SQUISH;
        SoundEvent breath = WonderlandSounds.RABBIT_BREATH.isPresent()
                ? WonderlandSounds.RABBIT_BREATH.get() : SoundEvents.PLAYER_BREATH;
        SoundEvent giggle = WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()
                ? WonderlandSounds.RABBIT_GIGGLE_EERIE.get() : SoundEvents.AMETHYST_BLOCK_CHIME;
        SoundEvent rearBreath = WonderlandSounds.REAR_BREATH.isPresent()
                ? WonderlandSounds.REAR_BREATH.get() : SoundEvents.WARDEN_HEARTBEAT;
        SoundEvent musicBox = WonderlandSounds.MUSIC_BOX_BROKEN.isPresent()
                ? WonderlandSounds.MUSIC_BOX_BROKEN.get() : SoundEvents.AMETHYST_BLOCK_CHIME;

        // Phase 0: Calm, oppressive steps forward + wet tile scrabbling, corner bump, mute pleading bubbles
        if (!playedStep1 && t >= 0.36F) {
            playedStep1 = true;
            player.playSound(SoundEvents.STONE_STEP, 0.34F, 0.72F);
            player.playSound(tickSound, 0.22F, 0.78F);
        }
        if (!playedStep2 && t >= 1.36F) {
            playedStep2 = true;
            player.playSound(SoundEvents.STONE_STEP, 0.38F, 0.68F);
            player.playSound(tickSound, 0.24F, 0.74F);
        }
        if (!playedRetreat1 && t >= PastRabbitStrangleTimeline.BEAT0_RETREAT1_START_SEC) {
            playedRetreat1 = true;
            player.playSound(squelch, 0.36F, 0.72F);
            player.playSound(fleshTug, 0.26F, 0.86F);
            player.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.26F, 0.76F);
        }
        if (!playedRetreat2 && t >= PastRabbitStrangleTimeline.BEAT0_RETREAT2_START_SEC) {
            playedRetreat2 = true;
            player.playSound(squelch, 0.42F, 0.68F);
            player.playSound(fleshTug, 0.32F, 0.80F);
            player.playSound(heartbeat, 0.42F, 0.86F);
        }
        if (!playedCornered && t >= PastRabbitStrangleTimeline.BEAT0_CORNERED_SEC) {
            playedCornered = true;
            // Soft bump against the dead-end wall + frantic mute bubbles as she realizes there is nowhere to run
            player.playSound(SoundEvents.STONE_STEP, 0.42F, 0.56F);
            player.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.40F, 0.74F);
            player.playSound(breath, 0.32F, 0.90F);
        }
        if (!playedCaress && t >= PastRabbitStrangleTimeline.BEAT0_CARESS_SEC) {
            playedCaress = true;
            player.playSound(breath, 0.36F, 0.92F);
            player.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.26F, 0.76F);
        }
        if (!playedTouch && t >= PastRabbitStrangleTimeline.BEAT0_TOUCH_SEC) {
            playedTouch = true;
            player.playSound(musicBox, 0.18F, 0.86F);
            player.playSound(heartbeat, 0.46F, 0.86F);
            player.playSound(fleshTug, 0.26F, 0.92F);
        }
        if (!playedJawSlide && t >= PastRabbitStrangleTimeline.BEAT0_JAW_SLIDE_SEC) {
            playedJawSlide = true;
            player.playSound(breath, 0.42F, 0.90F);
            player.playSound(fleshTug, 0.30F, 0.86F);
            player.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.34F, 0.70F);
            player.playSound(heartbeat, 0.52F, 0.90F);
        }

        // Phase 1: Sharp watch-lock -> sudden pounce-pin onto the wet porcelain tiles
        if (!playedLock && t >= PastRabbitStrangleTimeline.BEAT1_LOCK_SEC) {
            playedLock = true;
            player.playSound(lockSound, 0.92F, 0.68F);
            player.playSound(tickSound, 0.52F, 0.58F);
            player.playSound(heartbeat, 0.76F, 0.92F);
        }
        if (!playedPinImpact && t >= PastRabbitStrangleTimeline.BEAT1_PIN_IMPACT_SEC - 0.04F) {
            playedPinImpact = true;
            player.playSound(squelch, 0.80F, 0.60F);
            player.playSound(SoundEvents.GENERIC_SPLASH, 0.50F, 0.56F);
            player.playSound(fleshTug, 0.60F, 0.76F);
            player.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.54F, 0.66F);
            player.playSound(chestPulse, 0.74F, 0.88F);
        }

        // Phase 2: Fierce mute struggle (clawing cuffs, kicking wet tiles, frantic throat bubbles) + cognitive peel
        if (t >= PastRabbitStrangleTimeline.BEAT1_PIN_IMPACT_SEC + 0.15F
                && t < PastRabbitStrangleTimeline.BEAT3_SUFFOCATE_SEC + 0.40F) {
            if (elapsedTicks >= nextFightTick) {
                nextFightTick = elapsedTicks + 14;
                player.playSound(fleshTug, 0.44F, 0.76F + (elapsedTicks % 3) * 0.04F);
                player.playSound(squelch, 0.34F, 0.68F);
            }
        }
        if (!playedPeel && t >= PastRabbitStrangleTimeline.BEAT2_PEEL_SEC) {
            playedPeel = true;
            player.playSound(fleshSquirm, 0.58F, 0.74F);
            player.playSound(squelch, 0.48F, 0.62F);
            player.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.52F, 0.60F);
            player.playSound(chestPulse, 0.80F, 0.90F);
        }

        // Phase 2 -> 3: Accelerating chest-clock, intimate breath, frantic -> fading throat bubbles
        if (t >= PastRabbitStrangleTimeline.BEAT2_STRUGGLE_PEAK_SEC && t < PastRabbitStrangleTimeline.BEAT4_DEAD_SEC) {
            float prog = Mth.clamp((t - PastRabbitStrangleTimeline.BEAT2_STRUGGLE_PEAK_SEC)
                    / (PastRabbitStrangleTimeline.BEAT4_DEAD_SEC - PastRabbitStrangleTimeline.BEAT2_STRUGGLE_PEAK_SEC), 0.0F, 1.0F);
            if (elapsedTicks >= nextPulseTick) {
                int interval = Math.max(8, Math.round(Mth.lerp(prog, 14.0F, 9.0F) - smoothedStruggle * 3.0F));
                nextPulseTick = elapsedTicks + interval;
                player.playSound(chestPulse, 0.58F + prog * 0.24F, 0.86F + prog * 0.12F + smoothedStruggle * 0.08F);
                if (prog > 0.35F) {
                    player.playSound(heartbeat, 0.34F + smoothedStruggle * 0.22F, 0.82F + prog * 0.10F);
                }
            }
            if (t >= PastRabbitStrangleTimeline.BEAT3_SUFFOCATE_SEC && elapsedTicks >= nextBreathTick) {
                nextBreathTick = elapsedTicks + (prog > 0.72F ? 26 : 20);
                player.playSound(breath, 0.40F + prog * 0.16F, 0.90F + prog * 0.06F);
                if (prog > 0.50F) {
                    player.playSound(rearBreath, 0.28F, 0.86F);
                }
            }
            if (elapsedTicks >= nextBubbleTick) {
                boolean frantic = t < PastRabbitStrangleTimeline.BEAT3_SUFFOCATE_SEC;
                boolean fading = t >= PastRabbitStrangleTimeline.BEAT3_WEAKEN_SEC;
                nextBubbleTick = elapsedTicks + (frantic ? 7 : (fading ? 18 : 11));
                player.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP,
                        frantic ? 0.44F : (fading ? 0.20F : 0.34F),
                        frantic ? 0.72F : (fading ? 0.56F : 0.66F));
            }
        }

        // Warm breathy giggle spilling out of your own lips as the camera dips near her ear
        if (!playedWhisper && t >= PastRabbitStrangleTimeline.BEAT3_WHISPER_SEC) {
            playedWhisper = true;
            player.playSound(breath, 0.68F, 0.96F);
            player.playSound(rearBreath, 0.40F, 0.90F);
            player.playSound(giggle, 0.42F, 0.90F);
        }
        if (!playedWeaken && t >= PastRabbitStrangleTimeline.BEAT3_WEAKEN_SEC) {
            playedWeaken = true;
            player.playSound(fleshTug, 0.36F, 0.72F);
            player.playSound(squelch, 0.30F, 0.68F);
        }

        // Phase 4: Final silent arch & authoritative death settlement
        if (!playedArch && t >= PastRabbitStrangleTimeline.BEAT4_ARCH_SEC) {
            playedArch = true;
            player.playSound(fleshRip, 0.48F, 0.72F);
            player.playSound(SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 0.56F, 0.64F);
            player.playSound(squelch, 0.40F, 0.58F);
        }
        if (!playedDead && t >= PastRabbitStrangleTimeline.BEAT4_DEAD_SEC) {
            playedDead = true;
            player.playSound(heartbeat, 0.80F, 0.78F);
            player.playSound(squelch, 0.32F, 0.64F);
            if (WonderlandSounds.TINNITUS_RING.isPresent()) {
                player.playSound(WonderlandSounds.TINNITUS_RING.get(), 0.24F, 1.02F);
            }
        }

        // Phase 5: Lingering stroke across her cooling cheek, soft satisfied exhale, then watch resumes ticking
        if (!playedLingerCaress && t >= PastRabbitStrangleTimeline.BEAT5_LINGER_CARESS_SEC) {
            playedLingerCaress = true;
            player.playSound(fleshTug, 0.34F, 0.86F);
            player.playSound(breath, 0.44F, 0.90F);
        }
        if (!playedRelease && t >= PastRabbitStrangleTimeline.BEAT5_RELEASE_SEC) {
            playedRelease = true;
            player.playSound(squelch, 0.26F, 0.68F);
            player.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.22F, 0.80F);
        }
        if (!playedHandsTick && t >= PastRabbitStrangleTimeline.BEAT5_HANDS_GAZE_SEC) {
            playedHandsTick = true;
            player.playSound(tickSound, 0.46F, 0.74F);
            player.playSound(chestPulse, 0.44F, 0.86F);
        }
    }

    @Override
    public boolean hands(FirstPersonFrame frame, RenderHandEvent event) {
        if (!active) return false;
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return true;
        }
        Minecraft mc = frame.minecraft();
        float pt = event.getPartialTick();
        float t = (elapsedTicks + pt) / 20.0F;
        PastRabbitStrangleTimeline.Pose pose = PastRabbitStrangleTimeline.sample(t, smoothedStruggle);

        Vec3 camPos = sampleCameraWorldPos(pt);
        Vec3 front = Vec3.directionFromRotation(0.0F, faceYaw);
        Vec3 lookTarget = sampleLookTarget(pose);
        Vec3 forwardDir = lookTarget.subtract(camPos).normalize();
        Vec3 rightAxis = forwardDir.cross(new Vec3(0.0D, 1.0D, 0.0D)).normalize();
        Vec3 upAxis = rightAxis.cross(forwardDir).normalize();
        float rollRad = -pose.rollDeg() * Mth.DEG_TO_RAD;
        Vec3 rightRolled = rightAxis.scale(Mth.cos(rollRad)).add(upAxis.scale(Mth.sin(rollRad)));
        Vec3 upRolled = upAxis.scale(Mth.cos(rollRad)).subtract(rightAxis.scale(Mth.sin(rollRad)));

        // Track her throat smoothly through her corner retreat and sudden pounce-pin
        // (seated torso leans forward of Waist pivot: +0.135 - backoff = -0.1025 in corner)
        float pounceBlend = PastRabbitStrangleTimeline.smoothstep(
                PastRabbitStrangleTimeline.BEAT1_POUNCE_START_SEC, PastRabbitStrangleTimeline.BEAT1_PIN_IMPACT_SEC, t);
        float backoff = PastRabbitStrangleTimeline.bodyBackoffBlocks(t);
        float throatAlong = Mth.lerp(pounceBlend, 0.135F, PastRabbitStrangleTimeline.THROAT_FORWARD_REL) - backoff;
        float throatHeight = Mth.lerp(pounceBlend, 0.640F, PastRabbitStrangleTimeline.THROAT_HEIGHT);
        Vec3 throatWorld = anchorPos.add(front.scale(throatAlong)).add(0.0D, throatHeight, 0.0D);
        Vec3 rel = throatWorld.subtract(camPos);
        float throatX = (float) rel.dot(rightRolled);
        float throatY = (float) rel.dot(upRolled);
        float throatZ = -(float) rel.dot(forwardDir);

        float time = elapsedTicks + pt;
        float tremor = pose.gripTremor();
        float tremX = Mth.sin(time * 2.9F) * tremor;
        float tremY = Mth.cos(time * 3.5F) * tremor;

        float aspect = (float) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
        float configuredFov = mc.options.fov().get();
        float fovDeg = configuredFov * pose.fovScale();
        PastRabbitStrangleArms.INSTANCE.renderBoth(
                event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(),
                throatX, throatY, throatZ, aspect, fovDeg, time,
                pose.leftArm(), pose.rightArm(), tremX, tremY, pose.blushWarmth());
        return true;
    }

    @Override
    public void camera(FirstPersonFrame frame, ViewportEvent.ComputeCameraAngles event) {
        if (!active) return;
        float pt = (float) event.getPartialTick();
        float t = (elapsedTicks + pt) / 20.0F;
        PastRabbitStrangleTimeline.Pose pose = PastRabbitStrangleTimeline.sample(t, smoothedStruggle);

        Vec3 camPos = sampleCameraWorldPos(pt);
        Vec3 lookTarget = sampleLookTarget(pose);
        Vec3 dir = lookTarget.subtract(camPos);
        double horiz = Math.max(1.0E-4D, Math.hypot(dir.x, dir.z));
        float desiredYaw = (float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90.0F;
        float desiredPitch = (float) (-(Mth.atan2(dir.y, horiz) * Mth.RAD_TO_DEG));

        float lookBlend = PastRabbitStrangleTimeline.smoothstep(0.0F, 0.45F, t);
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
            float cx = width * 0.5F;
            float cy = height * 0.5F;
            float maxR = (float) Math.hypot(cx, cy);

            // 1. Cold abyssal underwater framing (turns icy blue-slate once her warmth fades after death)
            float coldShift = PastRabbitStrangleTimeline.smoothstep(
                    PastRabbitStrangleTimeline.BEAT4_DEAD_SEC, PastRabbitStrangleTimeline.BEAT5_LINGER_CARESS_SEC + 0.5F, t)
                    * (1.0F - PastRabbitStrangleTimeline.smoothstep(
                            PastRabbitStrangleTimeline.BEAT5_RISE_START_SEC, PastRabbitStrangleTimeline.BEAT5_RISE_END_SEC, t));
            if (pose.vignetteDarkAlpha() > 0.01F || coldShift > 0.01F) {
                int a = Mth.clamp(Math.round((pose.vignetteDarkAlpha() + coldShift * 0.16F) * 185.0F), 0, 195);
                int tint = coldShift > 0.2F ? 0x05131E : 0x09060E;
                int band = Math.max(32, height / 3);
                gui.fillGradient(0, 0, width, band, (a << 24) | tint, tint);
                gui.fillGradient(0, height - band, width, height, tint, (a << 24) | tint);
            }

            if (!gpuPost && pose.blurStrength() > 0.08F) {
                int haze = Mth.clamp(Math.round(pose.blurStrength() * 52.0F), 0, 78);
                gui.fill(0, 0, width, height, (haze << 24) | 0x100712);
            }

            // 2. Warm rose-wine flush blooming from the lower embrace outward (sensual warmth vs cold porcelain)
            if (pose.blushWarmth() > 0.01F) {
                gui.flush();
                resetOverlayGlState();
                // Soft lower-center rose bloom that warms the edges without muddying her pale face
                int edgeRoseA = Mth.clamp(Math.round(pose.blushWarmth() * 112.0F), 0, 118);
                drawFeatheredRing(mat, cx, height * 0.44F, maxR * 0.30F, maxR * 1.08F, 64,
                        148, 24, 54, 0, edgeRoseA);
                int breathRoseA = Mth.clamp(Math.round(pose.blushWarmth() * (34.0F + pose.pulseShock() * 26.0F)), 0, 62);
                drawFeatheredRing(mat, cx, height * 0.64F, 0.0F, maxR * 0.72F, 48,
                        178, 46, 78, breathRoseA, 0);
            }

            // 3. Subtle crimson-water ripple right as the fairytale glaze peels away (zero jumpscare)
            if (pose.peelFlickerAlpha() > 0.02F) {
                float ripple = 0.74F + 0.26F * Mth.sin(t * 36.0F);
                int washA = Mth.clamp(Math.round(pose.peelFlickerAlpha() * ripple * 96.0F), 0, 110);
                gui.fill(0, 0, width, height, (washA << 24) | 0x1C040B);
                int edgeA = Mth.clamp(Math.round(pose.peelFlickerAlpha() * 165.0F), 0, 180);
                int edgeBand = Math.max(24, height / 4);
                gui.fillGradient(0, 0, width, edgeBand, (edgeA << 24) | 0x52081A, 0x52081A);
                gui.fillGradient(0, height - edgeBand, width, height, 0x52081A, (edgeA << 24) | 0x52081A);
            }

            // 4. Restrained outer-edge blood-capillary filaments (only prominent when player struggles against the vessel)
            if (pose.veinAlpha() > 0.02F) {
                gui.flush();
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                float veinBoost = Mth.clamp(pose.veinAlpha() * (0.85F + 0.20F * pose.pulseShock()), 0.0F, 0.56F);
                RenderSystem.setShaderColor(0.76F, 0.14F, 0.26F, veinBoost);
                gui.blit(VEIN_VIGNETTE, 0, 0, 0, 0, width, height, width, height);
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            }

            gui.flush();

            // 5. Peripheral heartbeat pulse halo
            if (pose.pulseShock() > 0.05F) {
                resetOverlayGlState();
                float innerR = maxR * Mth.lerp(pose.pulseShock(), 0.78F, 0.52F);
                int outerA = Mth.clamp(Math.round(pose.pulseShock() * 92.0F), 0, 108);
                drawFeatheredRing(mat, cx, cy, innerR, maxR * 1.06F, 64, 114, 12, 32, 0, outerA);
            }

            // 6. Faint, wide-perimeter 00:00 gilded-crimson dial phantom (stays outside the face; no crosshair look)
            if (pose.clockAlpha() > 0.02F) {
                resetOverlayGlState();
                drawOuterClockArcs(mat, width, height, t, pose.clockAlpha(), smoothedStruggle);
            }

            // 7. Languid half-closed curved eyelid veil — the uncanny signature of White Rabbit savoring the kill
            if (pose.eyelidClose() > 0.01F) {
                resetOverlayGlState();
                drawLanguidEyelids(mat, width, height, pose.eyelidClose(), t, smoothedStruggle);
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

    private static void resetOverlayGlState() {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
    }

    /**
     * Draws a soft, curved upper-and-lower half-closed eyelid silhouette with feathered dark-velvet
     * inner edges, so the viewport feels like heavy, half-lidded eyes watching from inside the vessel.
     */
    private static void drawLanguidEyelids(
            Matrix4f pose, int width, int height, float close, float t, float struggle) {
        int segs = 40;
        float flutter = (0.004F + struggle * 0.010F) * Mth.sin(t * (5.2F + struggle * 9.0F));
        float eff = Mth.clamp(close + flutter, 0.0F, 0.58F);
        float topBase = height * (0.04F + eff * 0.42F);
        float botBase = height * (0.03F + eff * 0.34F);
        float topFeather = height * (0.14F + eff * 0.14F);
        float botFeather = height * (0.12F + eff * 0.12F);

        int solidA = Mth.clamp(Math.round(Mth.clamp(eff * 2.4F, 0.0F, 1.0F) * 232.0F), 0, 236);
        int midA = Mth.clamp(Math.round(solidA * 0.72F), 0, 180);

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = Tesselator.getInstance().getBuilder();

        // Upper lid solid curved veil
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segs; i++) {
            float u = i / (float) segs;
            float x = u * width;
            float arch = 1.0F - 4.0F * (u - 0.5F) * (u - 0.5F); // 1 at center, 0 at corners
            float yEdge = topBase * (1.28F - 0.52F * arch);
            buf.vertex(pose, x, 0.0F, 0.0F).color(8, 3, 11, solidA).endVertex();
            buf.vertex(pose, x, yEdge, 0.0F).color(14, 5, 16, midA).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());

        // Upper lid soft eyelash feather
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segs; i++) {
            float u = i / (float) segs;
            float x = u * width;
            float arch = 1.0F - 4.0F * (u - 0.5F) * (u - 0.5F);
            float y0 = topBase * (1.28F - 0.52F * arch);
            float y1 = y0 + topFeather * (0.85F + 0.25F * arch);
            buf.vertex(pose, x, y0, 0.0F).color(14, 5, 16, midA).endVertex();
            buf.vertex(pose, x, y1, 0.0F).color(28, 6, 20, 0).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());

        // Lower lid solid curved veil
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segs; i++) {
            float u = i / (float) segs;
            float x = u * width;
            float arch = 1.0F - 4.0F * (u - 0.5F) * (u - 0.5F);
            float yEdge = height - botBase * (1.24F - 0.48F * arch);
            buf.vertex(pose, x, yEdge, 0.0F).color(14, 5, 16, midA).endVertex();
            buf.vertex(pose, x, height, 0.0F).color(8, 3, 11, solidA).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());

        // Lower lid soft feather
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segs; i++) {
            float u = i / (float) segs;
            float x = u * width;
            float arch = 1.0F - 4.0F * (u - 0.5F) * (u - 0.5F);
            float y1 = height - botBase * (1.24F - 0.48F * arch);
            float y0 = y1 - botFeather * (0.85F + 0.25F * arch);
            buf.vertex(pose, x, y0, 0.0F).color(28, 6, 20, 0).endVertex();
            buf.vertex(pose, x, y1, 0.0F).color(14, 5, 16, midA).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());
    }

    /**
     * Delicate top-edge 00:00 gilded/crimson needle phantom (no crosshair ring framing the face) —
     * appears faintly at the upper lid edge on lock, peel, whisper, and resistance like a pendulum
     * suspended at midnight.
     */
    private static void drawOuterClockArcs(
            Matrix4f pose, int width, int height, float t, float alpha, float struggle) {
        float cx = width * 0.5F;
        float topY = height * 0.025F;
        float stemLen = height * (0.085F + struggle * 0.035F);
        float thick = Math.max(0.9F, Math.min(width, height) * 0.0022F);
        int goldA = Mth.clamp(Math.round(alpha * 72.0F), 0, 96);
        int crimsonA = Mth.clamp(Math.round(alpha * 92.0F), 0, 120);
        float jitter = struggle * 0.045F * Mth.sin(t * 28.0F);

        // Paired midnight needles pointing straight down from the top margin (00:00), jittering on struggle
        drawOrientedBar(pose, cx, topY, Mth.HALF_PI + jitter, 0.0F, stemLen * 0.78F, thick * 0.95F,
                214, 174, 118, goldA);
        drawOrientedBar(pose, cx, topY, Mth.HALF_PI - jitter * 0.6F, 0.0F, stemLen, thick * 1.25F,
                204, 38, 66, crimsonA);
        // Subtle twin tick marks flanking the top crown
        for (int s = -1; s <= 1; s += 2) {
            float tx = cx + s * width * 0.085F;
            drawOrientedBar(pose, tx, topY, Mth.HALF_PI, 0.0F, stemLen * 0.26F, thick * 0.65F,
                    186, 138, 92, goldA / 2);
        }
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
