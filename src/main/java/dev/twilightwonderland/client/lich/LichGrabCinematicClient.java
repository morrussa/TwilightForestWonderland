package dev.twilightwonderland.client.lich;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.cognitive.LichCognitivePerception;
import dev.twilightwonderland.cognitive.LichCognitivePerception.GrabBlinkState;
import dev.twilightwonderland.client.audio.WonderlandAudioDirector;
import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.client.firstperson.FirstPersonItemRenderer;
import dev.twilightwonderland.client.firstperson.FirstPersonLayer;
import dev.twilightwonderland.client.guillotine.GuillotinePostEffect;
import dev.twilightwonderland.combat.lich.LichNetwork;
import dev.twilightwonderland.combat.lich.WonderlandLich;
import dev.twilightwonderland.sen.ClientSen;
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
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * First-person visceral grab &amp; boot-stomp execution perspective for {@link WonderlandLich}.
 *
 * <p>Features full two-handed first-person arm choreography via {@link FirstPersonItemRenderer#wrist},
 * weighted dynamic camera framing (telephoto approach dread + impact head-snap toward chest/hilt/boot),
 * escalating arterial blood splatter with gravity drips, anatomical pain eyelids, and vacuum-silence
 * horror audio cues — with ZERO UI prompts or jumpscares.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class LichGrabCinematicClient implements FirstPersonLayer {
    public static final LichGrabCinematicClient INSTANCE = new LichGrabCinematicClient();

    private static final ResourceLocation VEIN_VIGNETTE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/hallucination/vein_vignette.png");
    private static final ResourceLocation BLOOD_SPLATTER =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/effects/revolver_blood_splatter.png");

    // Animated drip rivulets anchored to the major arterial pools in revolver_blood_splatter.png:
    // {nx, ny, widthPx, maxLengthFraction, speed}
    private static final float[][] BLOOD_DRIPS = {
            {0.79F, 0.21F, 2.2F, 0.42F, 1.25F},
            {0.89F, 0.48F, 2.5F, 0.36F, 1.10F},
            {0.16F, 0.20F, 2.1F, 0.38F, 1.15F},
            {0.08F, 0.51F, 2.4F, 0.34F, 1.00F},
            {0.49F, 0.11F, 2.0F, 0.44F, 1.30F},
            {0.65F, 0.12F, 1.8F, 0.38F, 1.15F},
            {0.31F, 0.13F, 1.7F, 0.34F, 1.05F},
            {0.91F, 0.14F, 2.3F, 0.42F, 1.22F},
            {0.70F, 0.37F, 1.5F, 0.28F, 0.92F},
            {0.14F, 0.35F, 1.6F, 0.30F, 0.95F},
            {0.84F, 0.64F, 1.9F, 0.26F, 0.90F}
    };

    private static final EnumSet<FirstPersonChannel> CHANNELS = EnumSet.of(
            FirstPersonChannel.CAMERA,
            FirstPersonChannel.FOV,
            FirstPersonChannel.HANDS,
            FirstPersonChannel.OVERLAY,
            FirstPersonChannel.AUDIO
    );

    private static final int RELEASE_BLEND_TICKS = 14;
    private static final int SAFETY_TIMEOUT_TICKS = 280;

    private boolean active;
    private int lichEntityId = -1;
    private UUID lichUuid;
    private LichNetwork.GrabStage stage = LichNetwork.GrabStage.RELEASE;
    private int stageTicks;
    private int totalTicks;
    private int missingLichTicks;
    private boolean heavy;
    private boolean escaped;

    private Vec3 lastLichPos = Vec3.ZERO;
    private float smoothedYaw;
    private float smoothedPitch;
    private boolean orientationInitialized;
    private float blinkVeil;
    private float impactFlash;
    private int impactColor = 0x8C0D1C;
    private float impactShake;
    private float painEyelid;
    private float bloodSplatter;
    private float bloodDripAge;
    private float frostRim;
    private float struggleJolt;
    private float struggleDir = 1.0F;
    private int clientStruggleCount;
    private boolean prevJumpDown;

    private CameraType savedCameraType;
    private boolean capturedCamera;

    private LichGrabCinematicClient() {
    }

    public static boolean isActive() {
        return INSTANCE.active;
    }

    public static boolean isControllingCamera() {
        return INSTANCE.active;
    }

    public static boolean isLockingInput() {
        return INSTANCE.active && INSTANCE.stage != LichNetwork.GrabStage.RELEASE;
    }

    static GrabBlinkState blinkFor(WonderlandLich lich, float partialTick) {
        if (!INSTANCE.active || INSTANCE.stage != LichNetwork.GrabStage.WALK || !lich.isAlive()) {
            return GrabBlinkState.NONE;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isAlive() || INSTANCE.findLich(mc) != lich
                || !new FirstPersonFrame(mc, mc.player, partialTick).firstPerson()) {
            return GrabBlinkState.NONE;
        }
        return INSTANCE.walkBlink(partialTick);
    }

    private GrabBlinkState walkBlink(float partialTick) {
        return stage == LichNetwork.GrabStage.WALK
                ? LichCognitivePerception.evaluateGrabWalkBlink(stageTicks + partialTick)
                : GrabBlinkState.NONE;
    }

    public static void handlePacket(LichNetwork.GrabCinematic packet) {
        INSTANCE.onPacket(packet);
    }

    private void onPacket(LichNetwork.GrabCinematic packet) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            finishAndRestore();
            return;
        }

        if (packet.stage() == LichNetwork.GrabStage.RELEASE) {
            if (!active) {
                return;
            }
            // Align player's actual orientation with the final cinematic look so release NEVER whips the camera!
            if (orientationInitialized) {
                float syncPitch = Mth.clamp(smoothedPitch, -52.0F, 45.0F);
                player.setYRot(smoothedYaw);
                player.setXRot(syncPitch);
                player.yRotO = smoothedYaw;
                player.xRotO = syncPitch;
            }
            this.stage = LichNetwork.GrabStage.RELEASE;
            this.stageTicks = 0;
            this.escaped = packet.escaped();
            if (this.escaped) {
                this.impactShake = Math.max(this.impactShake, 0.80F);
                this.impactFlash = Math.max(this.impactFlash, 0.34F);
                this.impactColor = 0xD8E4FF;
            } else {
                this.impactShake = Math.max(this.impactShake, 0.65F);
            }
            return;
        }

        if (!active) {
            if (!capturedCamera) {
                savedCameraType = mc.options.getCameraType();
                capturedCamera = true;
            }
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            this.active = true;
            this.totalTicks = 0;
            this.missingLichTicks = 0;
            this.orientationInitialized = false;
            this.blinkVeil = 0.0F;
            this.impactFlash = 0.0F;
            this.impactShake = 0.0F;
            this.painEyelid = 0.0F;
            this.bloodSplatter = 0.0F;
            this.bloodDripAge = 0.0F;
            this.frostRim = 0.0F;
            this.struggleJolt = 0.0F;
            this.clientStruggleCount = 0;
            this.prevJumpDown = mc.options.keyJump.isDown();
        }

        this.lichEntityId = packet.lichEntityId();
        this.lichUuid = packet.lichUuid();
        this.stage = packet.stage();
        this.stageTicks = packet.stageTick();
        this.heavy = packet.heavy();
        this.escaped = false;
        this.missingLichTicks = 0;

        WonderlandLich lich = findLich(mc);
        if (lich != null) {
            this.lastLichPos = lich.position();
        } else {
            double rad = Math.toRadians(packet.lichYaw());
            this.lastLichPos = player.position().add(Math.sin(rad) * 2.5, 0.0, -Math.cos(rad) * 2.5);
        }

        switch (packet.stage()) {
            case SLAM -> {
                this.impactShake = packet.heavy() ? 1.45F : 1.05F;
                this.impactFlash = packet.heavy() ? 0.56F : 0.38F;
                this.impactColor = 0x7A0B18;
                this.painEyelid = Math.max(this.painEyelid, 0.30F);
                this.bloodSplatter = Math.max(this.bloodSplatter, 0.14F);
            }
            case BLINK -> {
                // Cut BGM & ambient noise into dead stillness as the Lich vanishes & reforms 5 blocks away.
                WonderlandAudioDirector.triggerVacuumSilence(120);
                this.blinkVeil = 0.86F;
                this.impactShake = Math.max(this.impactShake, 0.36F);
            }
            case WALK -> {
                this.blinkVeil = Math.min(this.blinkVeil, 0.18F);
            }
            case PLANT -> {
                WonderlandAudioDirector.triggerVacuumSilence(105);
                this.impactShake = Math.max(this.impactShake, 0.24F);
            }
            case EXECUTE -> {
                this.impactShake = Math.max(this.impactShake, 0.35F);
            }
            default -> {
            }
        }
    }

    private WonderlandLich findLich(Minecraft mc) {
        if (mc.level == null || lichEntityId < 0) {
            return null;
        }
        Entity entity = mc.level.getEntity(lichEntityId);
        if (entity instanceof WonderlandLich lich && (lichUuid == null || lich.getUUID().equals(lichUuid))) {
            return lich;
        }
        return null;
    }

    private void finishAndRestore() {
        active = false;
        lichEntityId = -1;
        lichUuid = null;
        stage = LichNetwork.GrabStage.RELEASE;
        stageTicks = 0;
        totalTicks = 0;
        missingLichTicks = 0;
        orientationInitialized = false;
        blinkVeil = 0.0F;
        impactFlash = 0.0F;
        impactShake = 0.0F;
        painEyelid = 0.0F;
        bloodSplatter = 0.0F;
        bloodDripAge = 0.0F;
        frostRim = 0.0F;
        struggleJolt = 0.0F;
        clientStruggleCount = 0;
        prevJumpDown = false;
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
        return INSTANCE.sampleCameraWorldPos(partialTick);
    }

    private Vec3 sampleCameraWorldPos(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return Vec3.ZERO;
        }
        double px = Mth.lerp(partialTick, player.xo, player.getX());
        double py = Mth.lerp(partialTick, player.yo, player.getY());
        double pz = Mth.lerp(partialTick, player.zo, player.getZ());
        double standingEye = player.getEyeHeight();
        float t = stageTicks + partialTick;

        double pinnedHeight = switch (stage) {
            case SLAM -> {
                float drop = smoothstep(0.0F, 5.0F, t);
                yield Mth.lerp(drop, standingEye, 0.48);
            }
            case BLINK -> 0.47 + Math.sin((totalTicks + partialTick) * 0.30) * 0.018;
            case WALK -> {
                float stepThud = stepPulse(t);
                yield 0.46 + Math.sin((totalTicks + partialTick) * 0.28) * 0.022 - stepThud * 0.028;
            }
            case PLANT -> {
                double base = 0.52;
                if (t >= 22.0F) {
                    float punch = (float) Math.exp(-(t - 22.0F) * 0.34);
                    base -= punch * 0.09;
                }
                yield base;
            }
            case EXECUTE -> {
                double base = 0.58;
                base -= stompPulse(t, 15.0F) * 0.085;
                base -= stompPulse(t, 23.0F) * 0.105;
                base -= stompPulse(t, 39.0F) * 0.125;
                // Viscous ribcage tug lifts pinned torso slightly as Lich wrenches the blade!
                base += stompPulse(t, 55.0F) * 0.065;
                base += stompPulse(t, 58.0F) * 0.080;
                yield Mth.clamp(base, 0.40, 0.72);
            }
            case RELEASE -> {
                float u = smoothstep(0.0F, RELEASE_BLEND_TICKS, t);
                double spring = escaped ? Math.sin(u * Math.PI) * 0.15 : 0.0;
                yield Mth.lerp(u, 0.46, standingEye) + spring;
            }
        };

        // Subtle horizontal micro-jolt + reclined supine head offset during impale/stomp so the player's eyes
        // frame the diagonal blade plunged into their chest, the iron boot stomping the pommel, and the Lich's crown!
        double shakeX = 0.0;
        double shakeZ = 0.0;
        float amp = impactShake * 0.052F + struggleJolt * 0.036F;
        if (amp > 0.002F) {
            double phase = (totalTicks + partialTick) * 2.25;
            shakeX = Math.cos(phase) * amp;
            shakeZ = Math.sin(phase * 1.35) * amp;
        }

        double reclineBack = switch (stage) {
            case PLANT -> t >= 20.0F ? smoothstep(20.0F, 24.0F, t) * 0.50 : 0.0;
            case EXECUTE -> t < 56.0F ? 0.50 : Mth.lerp(smoothstep(56.0F, 64.0F, t), 0.50, 0.14);
            case RELEASE -> Mth.lerp(smoothstep(0.0F, RELEASE_BLEND_TICKS, t), 0.14, 0.0);
            default -> 0.0;
        };
        Vec3 awayFromLich = new Vec3(px - lastLichPos.x, 0.0, pz - lastLichPos.z);
        Vec3 reclineOffset = awayFromLich.lengthSqr() > 1.0E-4
                ? awayFromLich.normalize().scale(reclineBack)
                : Vec3.ZERO;

        Vec3 rawPos = new Vec3(px + shakeX + reclineOffset.x, py + pinnedHeight, pz + shakeZ + reclineOffset.z);
        // Wall-safety clamp: if pinned tightly against a wall, nudge slightly toward Lich to prevent block clipping.
        if (mc.level != null && stage != LichNetwork.GrabStage.RELEASE) {
            BlockPos bp = BlockPos.containing(rawPos);
            if (mc.level.getBlockState(bp).isSuffocating(mc.level, bp)) {
                Vec3 toLich = lastLichPos.subtract(px, py, pz);
                Vec3 flat = new Vec3(toLich.x, 0.0, toLich.z);
                if (flat.lengthSqr() > 1.0E-4) {
                    rawPos = rawPos.add(flat.normalize().scale(0.28));
                }
            }
        }
        return rawPos;
    }

    @Override
    public Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        return active ? CHANNELS : Set.of();
    }

    @Override
    public void tick(FirstPersonFrame frame) {
        if (!active) {
            return;
        }
        Minecraft mc = frame.minecraft();
        LocalPlayer player = frame.player();
        if (!player.isAlive()) {
            finishAndRestore();
            return;
        }

        totalTicks++;
        stageTicks++;
        if (bloodSplatter > 0.15F) {
            bloodDripAge += 1.0F;
        }

        if (stage == LichNetwork.GrabStage.RELEASE) {
            if (stageTicks >= RELEASE_BLEND_TICKS) {
                finishAndRestore();
            }
            decayFeedback();
            return;
        }

        if (!mc.options.getCameraType().isFirstPerson()) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }

        WonderlandLich lich = findLich(mc);
        if (lich != null && lich.isAlive()) {
            lastLichPos = lich.position();
            missingLichTicks = 0;
        } else {
            missingLichTicks++;
            if (missingLichTicks > 12) {
                finishAndRestore();
                return;
            }
        }

        if (totalTicks > SAFETY_TIMEOUT_TICKS) {
            finishAndRestore();
            return;
        }

        // Synced visceral pulses aligned to exact updated Blockbench keyframes!
        if (stage == LichNetwork.GrabStage.WALK && stageTicks % 16 == 1) {
            // Subtle heavy boot ground-thud tremor as the towering Lich steps closer.
            impactShake = Math.max(impactShake, 0.26F);
        } else if (stage == LichNetwork.GrabStage.PLANT) {
            if (stageTicks == 22) {
                // Cataclysmic diagonal chest impale!
                impactShake = 1.65F;
                impactFlash = 0.72F;
                impactColor = 0x9C0A1A;
                painEyelid = Math.max(painEyelid, 0.62F);
                bloodSplatter = Math.max(bloodSplatter, 0.42F);
                bloodDripAge = Math.max(bloodDripAge, 2.0F);
            }
        } else if (stage == LichNetwork.GrabStage.EXECUTE) {
            if (stageTicks == 15) {
                // Stomp 1: Crimson blood/wither crush
                impactShake = 1.25F;
                impactFlash = 0.54F;
                impactColor = 0x8F0B1A;
                painEyelid = Math.max(painEyelid, 0.54F);
                bloodSplatter = Math.max(bloodSplatter, 0.66F);
            } else if (stageTicks == 18) {
                // Stomp 1 visceral grind twist
                impactShake = Math.max(impactShake, 0.68F);
                painEyelid = Math.max(painEyelid, 0.42F);
            } else if (stageTicks == 23) {
                // Stomp 2: Rapid cyan frost/curse crush
                impactShake = 1.50F;
                impactFlash = 0.60F;
                impactColor = 0x1A6F92;
                painEyelid = Math.max(painEyelid, 0.62F);
                bloodSplatter = Math.max(bloodSplatter, 0.80F);
                frostRim = 0.85F;
            } else if (stageTicks == 39) {
                // Stomp 3: Cataclysmic Final Verdict Crush!
                impactShake = 2.05F;
                impactFlash = 0.78F;
                impactColor = 0x9E0814;
                painEyelid = 0.72F;
                bloodSplatter = 0.96F;
            } else if (stageTicks == 55 || stageTicks == 58) {
                // Two-beat viscous ribcage catch tug
                impactShake = Math.max(impactShake, 0.78F);
                painEyelid = Math.max(painEyelid, 0.44F);
                impactFlash = Math.max(impactFlash, 0.28F);
                impactColor = 0x7A0916;
            }
        }

        // Implicit Spacebar-mash struggle detection (zero UI; tactile camera & first-person hands recoil!).
        boolean jumpDown = mc.options.keyJump.isDown();
        if (jumpDown && !prevJumpDown && lichEntityId >= 0) {
            LichNetwork.sendGrabStruggle(lichEntityId);
            clientStruggleCount++;
            struggleJolt = Math.min(1.45F, struggleJolt + 0.76F);
            struggleDir = -struggleDir;
            player.playSound(SoundEvents.ARMOR_EQUIP_CHAIN, 0.46F, 0.85F + struggleJolt * 0.14F);
            player.playSound(SoundEvents.STONE_STEP, 0.34F, 0.70F);
        }
        prevJumpDown = jumpDown;

        decayFeedback();
    }

    private void decayFeedback() {
        blinkVeil = Math.max(0.0F, blinkVeil - 0.10F);
        impactFlash = Math.max(0.0F, impactFlash - 0.082F);
        impactShake = Math.max(0.0F, impactShake * 0.81F - 0.015F);
        struggleJolt = Math.max(0.0F, struggleJolt * 0.72F - 0.02F);
        frostRim = Math.max(0.0F, frostRim - 0.018F);
        float eyelidDecay = (stage == LichNetwork.GrabStage.EXECUTE && stageTicks >= 39 && stageTicks < 52) ? 0.042F : 0.075F;
        painEyelid = Math.max(0.0F, painEyelid - eyelidDecay);
        if (stage == LichNetwork.GrabStage.RELEASE) {
            bloodSplatter = Math.max(0.0F, bloodSplatter - 0.075F);
        }
    }

    @Override
    public void audioTick(FirstPersonFrame frame, boolean ownsAudio) {
        if (!ownsAudio || !active || stage == LichNetwork.GrabStage.RELEASE) {
            return;
        }
        LocalPlayer player = frame.player();
        SoundEvent heartbeat = WonderlandSounds.HEARTBEAT_CLOSE.isPresent()
                ? WonderlandSounds.HEARTBEAT_CLOSE.get()
                : SoundEvents.WARDEN_HEARTBEAT;

        if (stage == LichNetwork.GrabStage.BLINK && stageTicks == 2) {
            player.playSound(heartbeat, 0.80F, 0.88F);
        } else if (stage == LichNetwork.GrabStage.WALK) {
            // Accelerating close-ear chest heartbeat in the vacuum silence as the Lich stalks nearer.
            int interval = stageTicks > 24 ? 11 : 15;
            if (stageTicks % interval == 1) {
                float intensity = Mth.clamp(0.72F + stageTicks * 0.008F, 0.72F, 1.0F);
                player.playSound(heartbeat, intensity, 0.82F + stageTicks * 0.004F);
            }
        } else if (stage == LichNetwork.GrabStage.PLANT) {
            if (stageTicks == 14) {
                // Suspended breath heartbeat during the overhead guillotine hover.
                player.playSound(heartbeat, 0.96F, 0.76F);
            } else if (stageTicks == 22) {
                player.playSound(SoundEvents.PLAYER_BREATH, 0.78F, 0.56F);
            }
        } else if (stage == LichNetwork.GrabStage.EXECUTE) {
            if (stageTicks == 23) {
                player.playSound(heartbeat, 0.94F, 0.96F);
            } else if (stageTicks == 34) {
                // Single suspended heartbeat right beneath the hovering boot before final verdict.
                player.playSound(heartbeat, 1.0F, 0.72F);
            } else if (stageTicks == 39) {
                // Shock tinnitus ringing right as Stomp 3 pins the blade to the crossguard!
                if (WonderlandSounds.TINNITUS_RING.isPresent()) {
                    player.playSound(WonderlandSounds.TINNITUS_RING.get(), 0.56F, 0.96F);
                }
                player.playSound(heartbeat, 1.0F, 0.70F);
            } else if (stageTicks == 49) {
                player.playSound(SoundEvents.PLAYER_BREATH, 0.72F, 0.52F);
            }
        }
    }

    @Override
    public boolean hands(FirstPersonFrame frame, RenderHandEvent event) {
        if (!active) {
            return false;
        }
        // Cancel off-hand pass and render BOTH arms cleanly during the main-hand pass (same pattern as MedicineHandRenderer).
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return true;
        }
        LocalPlayer player = frame.player();
        if (player.isInvisible()
                || !(frame.minecraft().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer)) {
            return true;
        }
        renderPinnedFirstPersonArms(event, player);
        return true;
    }

    private void renderPinnedFirstPersonArms(RenderHandEvent event, LocalPlayer player) {
        float pt = event.getPartialTick();
        float t = stageTicks + pt;
        float time = totalTicks + pt;

        // Subtle panicked trembling that scales up under duress (approaching Lich, overhead blade, stomps).
        float trembleAmp = switch (stage) {
            case SLAM -> 0.005F;
            case BLINK -> 0.007F;
            case WALK -> 0.006F + Mth.clamp(t / 45.0F, 0.0F, 1.0F) * 0.007F;
            case PLANT -> t >= 11.0F && t < 22.0F ? 0.015F : 0.010F;
            case EXECUTE -> t < 41.0F ? 0.014F : 0.006F;
            case RELEASE -> 0.004F;
        };
        float tremX = Mth.sin(time * 2.7F) * trembleAmp;
        float tremY = Mth.cos(time * 3.3F) * trembleAmp;
        float breath = Mth.sin(time * 0.24F) * 0.014F;

        // Spacebar struggle impulse lifts alternating arms sharply upward so players FEEL escape progress with zero UI!
        float str = struggleJolt;
        float strProg = Mth.clamp(clientStruggleCount / 9.0F, 0.0F, 1.0F);
        float leftStrLift = str * (struggleDir > 0.0F ? 0.145F : 0.055F) + strProg * 0.045F;
        float rightStrLift = str * (struggleDir < 0.0F ? 0.145F : 0.055F) + strProg * 0.045F;

        // Target poses for Left (-1) and Right (+1) arms: {x, y, z, rotX, rotY, rotZ}
        // Note: FirstPersonItemRenderer.wrist() extends forearm along +Y from wrist.
        // Negative rotZ tilts LEFT arm diagonally up-right (inward); positive rotZ tilts RIGHT arm up-left (inward).
        // Low rotX (-16..+28 deg) presents full sleek forearm length instead of looking end-on at the wrist cap!
        float lx = -0.44F, ly = -0.46F, lz = -0.68F, lrx = 18.0F, lry = -14.0F, lrz = -44.0F;
        float rx = 0.46F, ry = -0.48F, rz = -0.70F, rrx = 14.0F, rry = 16.0F, rrz = 48.0F;

        switch (stage) {
            case SLAM -> {
                // Defensive cross-forearms (t 0..3) -> flung wide on impact -> asymmetric stunned floor brace.
                float blowOpen = smoothstep(1.5F, 6.5F, t);
                float settle = smoothstep(6.5F, 16.0F, t);
                lx = Mth.lerp(settle, Mth.lerp(blowOpen, -0.14F, -0.58F), -0.44F);
                ly = Mth.lerp(settle, Mth.lerp(blowOpen, -0.18F, -0.46F), -0.42F);
                lz = Mth.lerp(settle, Mth.lerp(blowOpen, -0.58F, -0.72F), -0.66F);
                lrx = Mth.lerp(settle, Mth.lerp(blowOpen, 14.0F, -8.0F), 20.0F);
                lry = Mth.lerp(settle, Mth.lerp(blowOpen, -22.0F, 10.0F), -14.0F);
                lrz = Mth.lerp(settle, Mth.lerp(blowOpen, -62.0F, -24.0F), -42.0F);

                rx = Mth.lerp(settle, Mth.lerp(blowOpen, 0.16F, 0.60F), 0.48F);
                ry = Mth.lerp(settle, Mth.lerp(blowOpen, -0.22F, -0.50F), -0.46F);
                rz = Mth.lerp(settle, Mth.lerp(blowOpen, -0.60F, -0.74F), -0.70F);
                rrx = Mth.lerp(settle, Mth.lerp(blowOpen, 12.0F, -12.0F), 14.0F);
                rry = Mth.lerp(settle, Mth.lerp(blowOpen, 20.0F, -12.0F), 18.0F);
                rrz = Mth.lerp(settle, Mth.lerp(blowOpen, 58.0F, 22.0F), 48.0F);
            }
            case BLINK, WALK -> {
                // Asymmetric desperate ground-scramble: left forearm braces/claws lower-left, right arm reaches/trembles
                // slightly higher on right; Spacebar thrusts forearms sharply inward/upward to signal escape progress!
                float creep = stage == LichNetwork.GrabStage.WALK ? smoothstep(0.0F, 34.0F, t) : 0.0F;
                float scramble = Mth.sin(time * 0.34F) * 0.024F;
                lx = -0.46F + creep * 0.05F + leftStrLift * 0.70F;
                ly = -0.44F + breath + scramble + leftStrLift * 1.15F;
                lz = -0.66F - str * 0.05F;
                lrx = 22.0F - leftStrLift * 52.0F;
                lry = -16.0F - leftStrLift * 40.0F;
                lrz = -40.0F - leftStrLift * 72.0F;

                rx = 0.48F - creep * 0.06F - rightStrLift * 0.70F;
                ry = -0.39F + breath - scramble + rightStrLift * 1.15F;
                rz = -0.68F - str * 0.05F;
                rrx = 14.0F - rightStrLift * 52.0F;
                rry = 20.0F + rightStrLift * 40.0F;
                rrz = 48.0F + rightStrLift * 72.0F;
            }
            case PLANT -> {
                // t 0..11: raise forearms wide in helpless guard framing the looming executioner;
                // t 12..21: trembling high-peripheral shield leaving center open for the suspended overhead blade;
                // t >= 22: blown apart on impale, then snapping diagonally inward to clutch the greatsword shaft!
                float raise = smoothstep(3.0F, 12.0F, t);
                float impaleShock = t >= 22.0F ? (float) Math.exp(-(t - 22.0F) * 0.55F) : 0.0F;
                float grabBlade = smoothstep(22.5F, 26.0F, t);

                float shieldLx = Mth.lerp(raise, -0.42F, -0.34F);
                float shieldLy = Mth.lerp(raise, -0.42F, -0.22F);
                float shieldLz = Mth.lerp(raise, -0.66F, -0.60F);
                float shieldLrx = Mth.lerp(raise, 20.0F, 14.0F);
                float shieldLry = Mth.lerp(raise, -16.0F, -26.0F);
                float shieldLrz = Mth.lerp(raise, -42.0F, -54.0F);

                float shieldRx = Mth.lerp(raise, 0.44F, 0.36F);
                float shieldRy = Mth.lerp(raise, -0.38F, -0.25F);
                float shieldRz = Mth.lerp(raise, -0.68F, -0.62F);
                float shieldRrx = Mth.lerp(raise, 14.0F, 12.0F);
                float shieldRry = Mth.lerp(raise, 20.0F, 28.0F);
                float shieldRrz = Mth.lerp(raise, 48.0F, 56.0F);

                // After impale: both forearms angled strongly inward toward chest-center clutching the impaling blade!
                lx = Mth.lerp(grabBlade, shieldLx, -0.20F) - impaleShock * 0.28F;
                ly = Mth.lerp(grabBlade, shieldLy, -0.34F) - impaleShock * 0.14F;
                lz = Mth.lerp(grabBlade, shieldLz, -0.58F);
                lrx = Mth.lerp(grabBlade, shieldLrx, 24.0F) - impaleShock * 20.0F;
                lry = Mth.lerp(grabBlade, shieldLry, -30.0F);
                lrz = Mth.lerp(grabBlade, shieldLrz, -58.0F) + impaleShock * 26.0F;

                rx = Mth.lerp(grabBlade, shieldRx, 0.22F) + impaleShock * 0.28F;
                ry = Mth.lerp(grabBlade, shieldRy, -0.38F) - impaleShock * 0.14F;
                rz = Mth.lerp(grabBlade, shieldRz, -0.60F);
                rrx = Mth.lerp(grabBlade, shieldRrx, 20.0F) - impaleShock * 20.0F;
                rry = Mth.lerp(grabBlade, shieldRry, 32.0F);
                rrz = Mth.lerp(grabBlade, shieldRrz, 54.0F) - impaleShock * 26.0F;
            }
            case EXECUTE -> {
                // Hands clutching & desperately prying up on the impaled blade shaft; each iron-boot stomp slams them down!
                float smash1 = stompPulse(t, 15.0F);
                float smash2 = stompPulse(t, 23.0F);
                float smash3 = stompPulse(t, 39.0F);
                float smash = Mth.clamp(smash1 * 0.85F + smash2 * 1.0F + smash3 * 1.35F, 0.0F, 1.4F);
                float limp = smoothstep(42.0F, 53.0F, t);
                float tugPull = (stompPulse(t, 55.0F) + stompPulse(t, 58.0F) * 1.15F) * 0.095F;

                float pushUp = (leftStrLift + rightStrLift) * 0.72F * (1.0F - limp);
                lx = Mth.lerp(limp, -0.20F, -0.48F) - smash * 0.10F;
                ly = Mth.lerp(limp, -0.34F + pushUp, -0.52F) - smash * 0.18F + tugPull + breath;
                lz = Mth.lerp(limp, -0.58F, -0.70F);
                lrx = Mth.lerp(limp, 24.0F, 10.0F) + smash * 14.0F;
                lry = Mth.lerp(limp, -30.0F, -10.0F);
                lrz = Mth.lerp(limp, -58.0F, -30.0F) + smash * 18.0F;

                rx = Mth.lerp(limp, 0.22F, 0.50F) + smash * 0.10F;
                ry = Mth.lerp(limp, -0.38F + pushUp, -0.54F) - smash * 0.18F + tugPull + breath;
                rz = Mth.lerp(limp, -0.60F, -0.72F);
                rrx = Mth.lerp(limp, 20.0F, 8.0F) + smash * 14.0F;
                rry = Mth.lerp(limp, 32.0F, 12.0F);
                rrz = Mth.lerp(limp, 54.0F, 28.0F) - smash * 18.0F;
            }
            case RELEASE -> {
                float u = smoothstep(0.0F, RELEASE_BLEND_TICKS, t);
                if (escaped) {
                    float burst = Mth.sin(u * Mth.PI);
                    lx = Mth.lerp(u, -0.24F, -0.66F) - burst * 0.14F;
                    ly = Mth.lerp(u, -0.30F, -0.82F) + burst * 0.10F;
                    lz = -0.62F - burst * 0.10F;
                    lrx = Mth.lerp(u, 18.0F, 4.0F);
                    lry = -20.0F;
                    lrz = -44.0F;

                    rx = Mth.lerp(u, 0.24F, 0.66F) + burst * 0.14F;
                    ry = Mth.lerp(u, -0.32F, -0.82F) + burst * 0.10F;
                    rz = -0.62F - burst * 0.10F;
                    rrx = Mth.lerp(u, 18.0F, 4.0F);
                    rry = 20.0F;
                    rrz = 44.0F;
                } else {
                    lx = Mth.lerp(u, -0.46F, -0.68F);
                    ly = Mth.lerp(u, -0.50F, -0.86F);
                    lz = Mth.lerp(u, -0.68F, -0.76F);
                    lrx = 12.0F;
                    lry = -12.0F;
                    lrz = -32.0F;

                    rx = Mth.lerp(u, 0.48F, 0.68F);
                    ry = Mth.lerp(u, -0.52F, -0.86F);
                    rz = Mth.lerp(u, -0.70F, -0.76F);
                    rrx = 10.0F;
                    rry = 12.0F;
                    rrz = 32.0F;
                }
            }
        }

        PoseStack pose = event.getPoseStack();
        drawArm(pose, event, player, HumanoidArm.LEFT, lx + tremX, ly + tremY, lz, lrx, lry, lrz);
        drawArm(pose, event, player, HumanoidArm.RIGHT, rx - tremX, ry - tremY, rz, rrx, rry, rrz);
    }

    private static void drawArm(PoseStack pose, RenderHandEvent event, LocalPlayer player, HumanoidArm arm,
                                float x, float y, float z, float rotX, float rotY, float rotZ) {
        pose.pushPose();
        try {
            pose.translate(x, y, z);
            pose.mulPose(Axis.ZP.rotationDegrees(rotZ));
            pose.mulPose(Axis.XP.rotationDegrees(rotX));
            pose.mulPose(Axis.YP.rotationDegrees(rotY));
            FirstPersonItemRenderer.wrist(pose, event, player, arm);
        } finally {
            pose.popPose();
        }
    }

    @Override
    public void camera(FirstPersonFrame frame, ViewportEvent.ComputeCameraAngles event) {
        if (!active) {
            return;
        }
        float pt = (float) event.getPartialTick();
        Minecraft mc = frame.minecraft();
        LocalPlayer player = frame.player();
        WonderlandLich lich = findLich(mc);
        Vec3 lichPos = lich != null
                ? new Vec3(Mth.lerp(pt, lich.xo, lich.getX()),
                Mth.lerp(pt, lich.yo, lich.getY()),
                Mth.lerp(pt, lich.zo, lich.getZ()))
                : lastLichPos;

        Vec3 camPos = sampleCameraWorldPos(pt);
        float t = stageTicks + pt;
        double flatDist = Math.hypot(lichPos.x - camPos.x, lichPos.z - camPos.z);

        // Dynamic look height: frames both the towering crowned Lich AND the chest/hilt/iron-boot on impact!
        double lookHeight = switch (stage) {
            case SLAM -> t < 5.0F ? 1.95 : 2.52;
            case BLINK -> 2.15;
            case WALK -> {
                // As the Lich stalks from 6 blocks to 2 blocks away, gaze rises up to its looming skull & crown.
                float close = 1.0F - Mth.clamp((float) ((flatDist - 2.1) / 3.8), 0.0F, 1.0F);
                yield Mth.lerp(close, 2.05, 2.55);
            }
            case PLANT -> {
                if (t < 11.0F) {
                    yield 2.30;
                } else if (t < 22.0F) {
                    // Stare straight up at the suspended guillotine greatsword hanging above the golden crown!
                    float lift = smoothstep(11.0F, 15.0F, t);
                    yield Mth.lerp(lift, 2.30, 3.05);
                } else {
                    // Violent downward head-snap toward chest/hilt on impale, then hold framing hilt + Lich!
                    float snap = (float) Math.exp(-(t - 22.0F) * 0.34F);
                    yield Mth.lerp(snap, 1.85, 0.92);
                }
            }
            case EXECUTE -> {
                // Between stomps: frame boot + crossguard + towering executioner; on stomp 3 hover: lift to knee/skull;
                // on each stomp crush: snap down to frame the iron boot driving the pommel into chest!
                double base = (t >= 30.0F && t < 39.0F) ? 2.40 : (t >= 52.0F ? 1.78 : 1.88);
                float snap = Mth.clamp(
                        stompPulse(t, 15.0F) * 0.85F
                                + stompPulse(t, 23.0F) * 0.92F
                                + stompPulse(t, 39.0F) * 1.05F,
                        0.0F, 1.0F);
                double h = Mth.lerp(snap, base, 1.12);
                // On ribcage tug (t=55, 58), head yanks slightly down toward the wrenching hilt.
                float tug = Mth.clamp(stompPulse(t, 55.0F) * 0.55F + stompPulse(t, 58.0F) * 0.70F, 0.0F, 0.85F);
                yield Mth.lerp(tug, h, 1.18);
            }
            case RELEASE -> 2.05;
        };

        Vec3 targetPoint = lichPos.add(0.0, lookHeight, 0.0);
        Vec3 delta = targetPoint.subtract(camPos);
        double horiz = Math.max(0.001, Math.hypot(delta.x, delta.z));
        float desiredYaw = (float) (Mth.atan2(delta.z, delta.x) * Mth.RAD_TO_DEG) - 90.0F;
        float desiredPitch = (float) (-(Mth.atan2(delta.y, horiz) * Mth.RAD_TO_DEG));
        desiredPitch = Mth.clamp(desiredPitch, -74.0F, 36.0F);

        if (!orientationInitialized) {
            smoothedYaw = player.getYRot();
            smoothedPitch = player.getXRot();
            orientationInitialized = true;
        }

        float trackSpeed = switch (stage) {
            case BLINK -> 0.22F; // Deliberate fearful sweep to spot where the Lich reformed!
            case PLANT -> t >= 22.0F ? 0.52F : 0.28F;
            case EXECUTE -> 0.42F;
            default -> 0.26F;
        };
        smoothedYaw = smoothedYaw + Mth.wrapDegrees(desiredYaw - smoothedYaw) * trackSpeed;
        smoothedPitch = Mth.lerp(trackSpeed, smoothedPitch, desiredPitch);

        float releaseFade = stage == LichNetwork.GrabStage.RELEASE
                ? 1.0F - smoothstep(0.0F, RELEASE_BLEND_TICKS, t)
                : 1.0F;

        float phase = (totalTicks + pt) * 2.05F;
        float shakeYaw = (float) Math.sin(phase * 1.4F) * impactShake * 4.4F + struggleJolt * struggleDir * 4.2F;
        float shakePitch = (float) Math.cos(phase * 1.1F) * impactShake * 3.5F - struggleJolt * 2.3F;
        float baseRoll = switch (stage) {
            case SLAM -> (heavy ? 14.5F : 11.5F) * (0.45F + 0.55F * (float) Math.exp(-t * 0.08F));
            case BLINK -> 6.5F + (float) Math.sin(t * 0.35F) * 2.4F;
            case WALK -> 5.2F + (float) Math.sin(t * 0.22F) * 2.6F + stepPulse(t) * 2.8F;
            case PLANT -> t >= 22.0F
                    ? -11.5F * (float) Math.exp(-(t - 22.0F) * 0.16F) - 3.5F
                    : 4.5F * (1.0F - smoothstep(10.0F, 16.0F, t));
            case EXECUTE -> (float) Math.sin(t * 0.32F) * 2.8F
                    + stompPulse(t, 15.0F) * 10.5F
                    - stompPulse(t, 23.0F) * 13.5F
                    + stompPulse(t, 39.0F) * 18.0F
                    - stompPulse(t, 55.0F) * 7.5F
                    + stompPulse(t, 58.0F) * 9.5F;
            case RELEASE -> 0.0F;
        };
        float roll = (baseRoll + (float) Math.sin(phase) * impactShake * 6.0F + struggleJolt * struggleDir * 5.6F) * releaseFade;

        float finalYaw = Mth.rotLerp(1.0F - releaseFade, smoothedYaw + shakeYaw, player.getYRot());
        float finalPitch = Mth.lerp(1.0F - releaseFade, smoothedPitch + shakePitch, player.getXRot());
        event.setYaw(finalYaw);
        event.setPitch(Mth.clamp(finalPitch, -84.0F, 84.0F));
        event.setRoll(roll);
    }

    @Override
    public void fov(FirstPersonFrame frame, ViewportEvent.ComputeFov event) {
        if (!active || !event.usedConfiguredFov()) {
            return;
        }
        float pt = (float) event.getPartialTick();
        float t = stageTicks + pt;
        float scale = switch (stage) {
            case SLAM -> 1.03F - 0.05F * (float) Math.exp(-t * 0.12F);
            case BLINK -> Mth.lerp(smoothstep(0.0F, 10.0F, t), 1.04F, 0.98F);
            case WALK -> Mth.lerp(smoothstep(0.0F, 36.0F, t), 0.98F, 0.85F) + stepPulse(t) * 0.015F;
            case PLANT -> t < 22.0F
                    ? Mth.lerp(smoothstep(10.0F, 21.0F, t), 0.86F, 0.81F)
                    : 0.84F + 0.14F * (float) Math.exp(-(t - 22.0F) * 0.28F);
            case EXECUTE -> {
                float base = (t >= 30.0F && t < 39.0F)
                        ? Mth.lerp(smoothstep(30.0F, 38.0F, t), 0.89F, 0.83F)
                        : 0.90F;
                yield base
                        + stompPulse(t, 15.0F) * 0.10F
                        + stompPulse(t, 23.0F) * 0.13F
                        + stompPulse(t, 39.0F) * 0.18F
                        - stompPulse(t, 55.0F) * 0.05F;
            }
            case RELEASE -> Mth.lerp(smoothstep(0.0F, RELEASE_BLEND_TICKS, t), 0.93F, 1.0F);
        };
        event.setFOV(event.getFOV() * scale);
    }

    @Override
    public void overlay(FirstPersonFrame frame, GuiGraphics gui) {
        if (!active) {
            return;
        }
        Minecraft mc = frame.minecraft();
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        float pt = frame.partialTick();
        float t = (totalTicks + pt) / 20.0F;
        float pinFade = stage == LichNetwork.GrabStage.RELEASE
                ? 1.0F - smoothstep(0.0F, RELEASE_BLEND_TICKS, stageTicks + pt)
                : 1.0F;

        // 0. Real GPU Gaussian optical defocus & chromatic aberration during impacts/blinks (shader-safe).
        float defocus = Mth.clamp(impactShake * 0.24F + blinkVeil * 0.34F + painEyelid * 0.20F, 0.0F, 0.58F) * pinFade;
        if (defocus > 0.02F) {
            GuillotinePostEffect.apply(mc, defocus, t, false, pt);
        } else {
            GuillotinePostEffect.release();
        }

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        try {
            Matrix4f mat = gui.pose().last().pose();

            // 1. Dark necrotic dread peripheral framing (leaves center completely clear for the Lich!).
            float baseVignette = (stage == LichNetwork.GrabStage.EXECUTE ? 0.44F : 0.30F) * pinFade;
            if (baseVignette > 0.01F) {
                int a = Mth.clamp(Math.round(baseVignette * 205.0F), 0, 205);
                int band = Math.max(28, height / 4);
                int col = 0x120316;
                gui.fillGradient(0, 0, width, band, (a << 24) | col, col);
                gui.fillGradient(0, height - band, width, height, col, (a << 24) | col);
            }

            // 2. Pulsing capillary vein vignette (organic blood-pressure horror).
            float beat = 0.88F + 0.12F * Mth.sin(t * 7.2F);
            float veinAlpha = Mth.clamp((0.26F + bloodSplatter * 0.56F) * beat * pinFade, 0.0F, 0.85F);
            if (veinAlpha > 0.02F) {
                gui.flush();
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                float rTint = frostRim > 0.25F ? Mth.lerp(frostRim * 0.55F, 0.78F, 0.25F) : 0.78F;
                float gTint = frostRim > 0.25F ? Mth.lerp(frostRim * 0.55F, 0.05F, 0.55F) : 0.05F;
                float bTint = frostRim > 0.25F ? Mth.lerp(frostRim * 0.55F, 0.09F, 0.78F) : 0.09F;
                RenderSystem.setShaderColor(rTint, gTint, bTint, veinAlpha);
                gui.blit(VEIN_VIGNETTE, 0, 0, 0, 0, width, height, width, height);
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            }

            // 3. Escalating arterial blood splatter texture + creeping wet gravity blood drips!
            float splatAlpha = Mth.clamp(bloodSplatter * 0.92F * pinFade, 0.0F, 0.92F);
            if (splatAlpha > 0.02F) {
                gui.flush();
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, splatAlpha);
                gui.blit(BLOOD_SPLATTER, 0, 0, 0, 0, width, height, width, height);
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                gui.flush();

                float dripProg = Mth.clamp((bloodDripAge + pt) / 58.0F, 0.0F, 1.0F);
                if (dripProg > 0.02F) {
                    RenderSystem.enableBlend();
                    RenderSystem.defaultBlendFunc();
                    RenderSystem.disableDepthTest();
                    RenderSystem.depthMask(false);
                    RenderSystem.disableCull();
                    drawBloodDrips(mat, width, height, splatAlpha, dripProg, bloodSplatter);
                }
            }

            // 4. Impact peripheral pulse (crimson impale/stomp / frost-cyan curse / escape spark).
            if (impactFlash > 0.01F) {
                int a = Mth.clamp(Math.round(impactFlash * 150.0F), 0, 150);
                int band = Math.max(36, height / 3);
                gui.fillGradient(0, 0, width, band, (a << 24) | impactColor, impactColor);
                gui.fillGradient(0, height - band, width, height, impactColor, (a << 24) | impactColor);
            }

            // 5. Twilight Blink violet-obsidian veil (soft 0-jumpscare shroud as Lich vanishes & reforms).
            if (blinkVeil > 0.01F) {
                int a = Mth.clamp(Math.round(blinkVeil * 195.0F), 0, 195);
                gui.fill(0, 0, width, height, (a << 24) | 0x130422);
            }

            gui.flush();

            // The walk flutter closes fully at both model swaps.
            float lidClose = Math.max(painEyelid, walkBlink(pt).eyelidClose()) * pinFade;
            if (lidClose > 0.02F) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.disableCull();
                drawCurvedEyelids(mat, width, height, lidClose);

                // Subtle Wonderland lore echo at low SEN during the peak Stomp 3 agony blackout (0 jumpscare).
                if (stage == LichNetwork.GrabStage.EXECUTE && lidClose > 0.56F && ClientSen.get() <= 45) {
                    float echo = Mth.clamp((lidClose - 0.56F) / 0.30F, 0.0F, 1.0F) * 0.34F;
                    drawSubtleZeroHourEcho(mat, width, height, echo);
                }
            }
            gui.flush();
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    private static void drawBloodDrips(Matrix4f pose, int width, int height,
                                       float alpha, float dripProgress, float severity) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        int count = severity > 0.78F ? BLOOD_DRIPS.length : (severity > 0.45F ? 7 : 4);
        int coreAlpha = Mth.clamp(Math.round(alpha * 224.0F), 0, 232);
        float dripCurve = dripProgress * (1.72F - 0.72F * dripProgress);

        for (int i = 0; i < count; i++) {
            float[] d = BLOOD_DRIPS[i];
            float x = d[0] * width;
            float topY = d[1] * height;
            float halfW = Math.max(1.0F, d[2] * (height / 270.0F) * 0.54F);
            float len = d[3] * height * dripCurve * d[4];
            if (len > 2.0F) {
                drawBloodDrip(pose, x, topY, len, halfW, 92, 4, 11, coreAlpha);
            }
        }
    }

    private static void drawBloodDrip(Matrix4f pose, float x, float topY, float length, float halfW,
                                      int r, int g, int b, int alpha) {
        int segments = 8;
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segments; i++) {
            float u = i / (float) segments;
            float y = topY + length * u;
            float pinch = u < 0.78F ? Mth.lerp(u / 0.78F, 1.12F, 0.42F)
                    : Mth.lerp((u - 0.78F) / 0.22F, 0.42F, 1.32F);
            if (i == segments) pinch = 0.24F;
            float wobble = Mth.sin(u * 7.2F + x * 0.05F) * halfW * 0.34F;
            int segA = Math.round(alpha * (0.68F + 0.32F * u));
            buf.vertex(pose, x + wobble - halfW * pinch, y, 0.0F).color(r, g, b, segA).endVertex();
            buf.vertex(pose, x + wobble + halfW * pinch, y, 0.0F).color(r, g, b, segA).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());
    }

    public static void drawCurvedEyelids(Matrix4f pose, int width, int height, float close) {
        close = Mth.clamp(close, 0.0F, 1.0F);
        float halfH = height * 0.5F;
        int segments = 64;
        float feather = Math.max(16.0F, height * (0.16F * (1.0F - close * 0.55F)));
        float arch = height * 0.11F * (1.0F - close * 0.82F);

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();

        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segments; i++) {
            float u = i / (float) segments;
            float x = u * width;
            float nx = u * 2.0F - 1.0F;
            float y = Mth.clamp(close * (halfH + 4.0F) + nx * nx * arch, 0.0F, height);
            buf.vertex(pose, x, 0.0F, 0.0F).color(5, 2, 7, 255).endVertex();
            buf.vertex(pose, x, y, 0.0F).color(5, 2, 7, 255).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());

        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segments; i++) {
            float u = i / (float) segments;
            float x = u * width;
            float nx = u * 2.0F - 1.0F;
            float y = Mth.clamp(height - (close * (halfH + 4.0F) + nx * nx * arch), 0.0F, height);
            buf.vertex(pose, x, y, 0.0F).color(5, 2, 7, 255).endVertex();
            buf.vertex(pose, x, height, 0.0F).color(5, 2, 7, 255).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());

        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segments; i++) {
            float u = i / (float) segments;
            float x = u * width;
            float nx = u * 2.0F - 1.0F;
            float y0 = Mth.clamp(close * (halfH + 4.0F) + nx * nx * arch, 0.0F, height);
            float y1 = Math.min(height, y0 + feather);
            buf.vertex(pose, x, y0, 0.0F).color(5, 2, 7, 235).endVertex();
            buf.vertex(pose, x, y1, 0.0F).color(5, 2, 7, 0).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());

        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= segments; i++) {
            float u = i / (float) segments;
            float x = u * width;
            float nx = u * 2.0F - 1.0F;
            float y1 = Mth.clamp(height - (close * (halfH + 4.0F) + nx * nx * arch), 0.0F, height);
            float y0 = Math.max(0.0F, y1 - feather);
            buf.vertex(pose, x, y0, 0.0F).color(5, 2, 7, 0).endVertex();
            buf.vertex(pose, x, y1, 0.0F).color(5, 2, 7, 235).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());
    }

    private static void drawSubtleZeroHourEcho(Matrix4f pose, int width, int height, float alpha) {
        int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 120);
        if (a <= 2) return;
        float cx = width * 0.5F;
        float cy = height * 0.5F;
        float r = Math.min(width, height) * 0.32F;
        float thick = Math.max(1.2F, r * 0.018F);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        int segs = 60;
        for (int i = 0; i <= segs; i++) {
            float ang = (i / (float) segs) * Mth.TWO_PI;
            float cos = Mth.cos(ang);
            float sin = Mth.sin(ang);
            buf.vertex(pose, cx + cos * (r - thick), cy + sin * (r - thick), 0.0F).color(185, 34, 52, a).endVertex();
            buf.vertex(pose, cx + cos * (r + thick), cy + sin * (r + thick), 0.0F).color(185, 34, 52, a).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());
    }

    @Override
    public void reset() {
        finishAndRestore();
    }

    private static float stepPulse(float t) {
        float phase = t % 16.0F;
        if (phase < 1.0F) {
            return 0.0F;
        }
        return (float) Math.exp(-(phase - 1.0F) * 0.55F);
    }

    private static float stompPulse(float t, float hitTick) {
        if (t < hitTick) {
            return 0.0F;
        }
        return (float) Math.exp(-(t - hitTick) * 0.36F);
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float u = Mth.clamp((x - edge0) / Math.max(0.0001F, edge1 - edge0), 0.0F, 1.0F);
        return u * u * (3.0F - 2.0F * u);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        INSTANCE.finishAndRestore();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!isLockingInput()) {
            return;
        }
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
    public static void onBlockOverlay(RenderBlockScreenEffectEvent event) {
        if (INSTANCE.active) {
            event.setCanceled(true);
        }
    }
}
