package dev.twilightwonderland.client.hatter;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.client.firstperson.FirstPersonLayer;
import dev.twilightwonderland.sound.WonderlandSounds;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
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

import java.util.EnumSet;
import java.util.Set;

/**
 * Player-initiated Lv.3 first-person Tea-for-Two whisper & stolen kiss cinematic for Mad Hatter.
 * Driven purely by relative player ↔ Mad Hatter eye positions so it works cleanly regardless of
 * any player modifications to the Tea Deck or surrounding blocks.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class MadHatterTeaCinematicClient implements FirstPersonLayer {
    public static final MadHatterTeaCinematicClient INSTANCE = new MadHatterTeaCinematicClient();

    private boolean active;
    private boolean lowSen;
    private int durationTicks;
    private int elapsedTicks;
    private Vec3 startEye = Vec3.ZERO;
    private Vec3 hatterFace = Vec3.ZERO;
    private float startYaw;
    private float startPitch;
    private float targetYaw;
    private float targetPitch;
    private boolean playedClink;
    private boolean playedKissBeat;
    private boolean playedLowSenSnip;
    private CameraType savedCamera;
    private boolean capturedCamera;

    private MadHatterTeaCinematicClient() {}

    public static boolean isActive() {
        return INSTANCE.active;
    }

    public static boolean isControllingCamera() {
        return INSTANCE.active;
    }

    public static void start(Vec3 hatterPos, boolean lowSen, int durationTicks) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;

        if (!INSTANCE.capturedCamera) {
            INSTANCE.savedCamera = mc.options.getCameraType();
            INSTANCE.capturedCamera = true;
        }
        mc.options.setCameraType(CameraType.FIRST_PERSON);

        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 face = hatterPos.add(0.0D, 1.46D, 0.0D);
        Vec3 dir = face.subtract(eye);
        double horiz = Math.max(0.001D, Math.hypot(dir.x, dir.z));
        float yaw = (float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90.0F;
        float pitch = (float) (-(Mth.atan2(dir.y, horiz) * Mth.RAD_TO_DEG));

        INSTANCE.active = true;
        INSTANCE.lowSen = lowSen;
        INSTANCE.durationTicks = Math.max(60, durationTicks);
        INSTANCE.elapsedTicks = 0;
        INSTANCE.startEye = eye;
        INSTANCE.hatterFace = face;
        INSTANCE.startYaw = player.getYRot();
        INSTANCE.startPitch = player.getXRot();
        INSTANCE.targetYaw = yaw;
        INSTANCE.targetPitch = Mth.clamp(pitch, -30.0F, 24.0F);
        INSTANCE.playedClink = false;
        INSTANCE.playedKissBeat = false;
        INSTANCE.playedLowSenSnip = false;
    }

    public static Vec3 computeCameraWorldPos(float partialTick) {
        float t = (INSTANCE.elapsedTicks + partialTick) / 20.0F;
        var pose = MadHatterTeaTimeline.sample(t, INSTANCE.lowSen);
        Vec3 base = INSTANCE.startEye.lerp(INSTANCE.hatterFace, pose.forwardProgress());
        return new Vec3(base.x, base.y + pose.verticalOffset(), base.z);
    }

    private void finishAndRestore() {
        active = false;
        elapsedTicks = 0;
        if (capturedCamera) {
            Minecraft mc = Minecraft.getInstance();
            if (savedCamera != null) mc.options.setCameraType(savedCamera);
            capturedCamera = false;
            savedCamera = null;
        }
    }

    @Override
    public Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        return active ? EnumSet.allOf(FirstPersonChannel.class) : Set.of();
    }

    @Override
    public void tick(FirstPersonFrame frame) {
        if (!active) return;
        elapsedTicks++;
        if (elapsedTicks >= durationTicks || elapsedTicks > 160) {
            finishAndRestore();
            return;
        }
        if (!frame.minecraft().options.getCameraType().isFirstPerson()) {
            frame.minecraft().options.setCameraType(CameraType.FIRST_PERSON);
        }
    }

    @Override
    public void audioTick(FirstPersonFrame frame, boolean ownsAudio) {
        if (!active || !ownsAudio) return;
        LocalPlayer player = frame.player();
        float t = elapsedTicks / 20.0F;
        if (!playedClink && t >= 0.45F) {
            playedClink = true;
            player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.48F, 1.42F);
        }
        if (!playedKissBeat && t >= 1.45F) {
            playedKissBeat = true;
            var beat = WonderlandSounds.HEARTBEAT_CLOSE.isPresent()
                    ? WonderlandSounds.HEARTBEAT_CLOSE.get() : SoundEvents.WARDEN_HEARTBEAT;
            player.playSound(beat, 0.55F, 1.06F);
        }
        if (lowSen && !playedLowSenSnip && t >= 2.75F) {
            playedLowSenSnip = true;
            player.playSound(SoundEvents.SHEEP_SHEAR, 0.55F, 1.45F);
        }
    }

    @Override
    public void camera(FirstPersonFrame frame, ViewportEvent.ComputeCameraAngles event) {
        if (!active) return;
        float t = (elapsedTicks + (float) event.getPartialTick()) / 20.0F;
        var pose = MadHatterTeaTimeline.sample(t, lowSen);
        float blend = Mth.clamp(t / 0.65F, 0.0F, 1.0F);
        float yaw = Mth.rotLerp(blend, startYaw, targetYaw) + pose.yawOffsetDeg();
        float pitch = Mth.lerp(blend, startPitch, targetPitch) + pose.pitchOffsetDeg();
        event.setYaw(yaw);
        event.setPitch(pitch);
        event.setRoll(pose.rollDeg());
    }

    @Override
    public void fov(FirstPersonFrame frame, ViewportEvent.ComputeFov event) {
        if (!active) return;
        float t = (elapsedTicks + (float) event.getPartialTick()) / 20.0F;
        var pose = MadHatterTeaTimeline.sample(t, lowSen);
        event.setFOV(event.getFOV() * pose.fovScale());
    }

    @Override
    public boolean hands(FirstPersonFrame frame, RenderHandEvent event) {
        return active;
    }

    @Override
    public void overlay(FirstPersonFrame frame, GuiGraphics g) {
        if (!active) return;
        float t = (elapsedTicks + frame.partialTick()) / 20.0F;
        var pose = MadHatterTeaTimeline.sample(t, lowSen);
        int w = frame.minecraft().getWindow().getGuiScaledWidth();
        int h = frame.minecraft().getWindow().getGuiScaledHeight();

        // Warm wine-crimson & amber tea candlelight wash
        int warmA = (int) (Mth.clamp(pose.warmAmberAlpha(), 0.0F, 0.65F) * 140.0F);
        if (warmA > 0) {
            g.fill(0, 0, w, h, (warmA << 24) | 0x4A1220);
        }

        // Playful wide hat-brim shade sweeping gently across top third
        int hatH = (int) (h * 0.24F * pose.hatShadowAlpha());
        if (hatH > 2) {
            g.fillGradient(0, 0, w, hatH, 0xCC160C18, 0x00160C18);
        }

        // Soft upper/lower eyelid curtains during stolen whisper/kiss
        int lidH = (int) (h * 0.42F * pose.eyelidClose());
        if (lidH > 1) {
            g.fill(0, 0, w, lidH, 0xF0120A14);
            g.fill(0, h - lidH, w, h, 0xF0120A14);
        }

        // Low-SEN uncanny crimson-silk thread glint across vision
        if (pose.crimsonThreadFlash() > 0.05F) {
            int a = (int) (pose.crimsonThreadFlash() * 210.0F);
            int threadCol = (a << 24) | 0xD91E46;
            g.fill(0, h / 2 - 1, w, h / 2 + 1, threadCol);
            g.fill(w / 2 - 2, 0, w / 2 + 2, h, (a / 3 << 24) | 0xA81434);
        }

        // Soft whispered subtitle line during the peak closeness beat
        if (t >= 1.25F && t <= 3.35F) {
            Component caption = Component.translatable(lowSen
                    ? "cinematic.twilight_wonderland.mad_hatter.whisper_low"
                    : "cinematic.twilight_wonderland.mad_hatter.whisper");
            int textAlpha = (int) (Mth.clamp(Math.min((t - 1.25F) * 3.0F, (3.35F - t) * 3.0F), 0.0F, 1.0F) * 235.0F);
            if (textAlpha > 12) {
                g.drawCenteredString(frame.minecraft().font, caption, w / 2, h - 38,
                        (textAlpha << 24) | (lowSen ? 0xFF9CB4 : 0xFFF7E2C2));
            }
        }
    }

    @Override
    public void reset() {
        finishAndRestore();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void lockMovement(MovementInputUpdateEvent event) {
        if (!INSTANCE.active) return;
        var in = event.getInput();
        in.forwardImpulse = 0.0F;
        in.leftImpulse = 0.0F;
        in.jumping = false;
        in.shiftKeyDown = false;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void blockClicks(InputEvent.InteractionKeyMappingTriggered event) {
        if (INSTANCE.active) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void hideHud(RenderGuiEvent.Pre event) {
        if (INSTANCE.active) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onDisconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        INSTANCE.finishAndRestore();
    }
}
