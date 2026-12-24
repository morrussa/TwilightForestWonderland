package dev.twilightwonderland.client.lake;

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
 * Player-initiated Lv.3 first-person Sunken Warmth silent embrace cinematic for Past Rabbit (23:59).
 * Relies strictly on relative player ↔ Past Rabbit positions — zero terrain/furniture assumptions.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class PastRabbitEmbraceCinematicClient implements FirstPersonLayer {
    public static final PastRabbitEmbraceCinematicClient INSTANCE = new PastRabbitEmbraceCinematicClient();

    private boolean active;
    private boolean lowSen;
    private int durationTicks;
    private int elapsedTicks;
    private Vec3 startEye = Vec3.ZERO;
    private Vec3 rabbitFace = Vec3.ZERO;
    private float startYaw;
    private float startPitch;
    private float targetYaw;
    private float targetPitch;
    private boolean playedBubble1;
    private boolean playedHeartbeat;
    private boolean playedLowSenChime;
    private CameraType savedCamera;
    private boolean capturedCamera;

    private PastRabbitEmbraceCinematicClient() {}

    public static boolean isActive() {
        return INSTANCE.active;
    }

    public static boolean isControllingCamera() {
        return INSTANCE.active;
    }

    public static void start(Vec3 rabbitPos, boolean lowSen, int durationTicks) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;

        if (!INSTANCE.capturedCamera) {
            INSTANCE.savedCamera = mc.options.getCameraType();
            INSTANCE.capturedCamera = true;
        }
        mc.options.setCameraType(CameraType.FIRST_PERSON);

        Vec3 eye = player.getEyePosition(1.0F);
        // Past Rabbit often sits on lake tiles (eye height ~1.05 when seated, ~1.35 standing)
        Vec3 face = rabbitPos.add(0.0D, 1.12D, 0.0D);
        Vec3 dir = face.subtract(eye);
        double horiz = Math.max(0.001D, Math.hypot(dir.x, dir.z));
        float yaw = (float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90.0F;
        float pitch = (float) (-(Mth.atan2(dir.y, horiz) * Mth.RAD_TO_DEG));

        INSTANCE.active = true;
        INSTANCE.lowSen = lowSen;
        INSTANCE.durationTicks = Math.max(60, durationTicks);
        INSTANCE.elapsedTicks = 0;
        INSTANCE.startEye = eye;
        INSTANCE.rabbitFace = face;
        INSTANCE.startYaw = player.getYRot();
        INSTANCE.startPitch = player.getXRot();
        INSTANCE.targetYaw = yaw;
        INSTANCE.targetPitch = Mth.clamp(pitch, -32.0F, 34.0F);
        INSTANCE.playedBubble1 = false;
        INSTANCE.playedHeartbeat = false;
        INSTANCE.playedLowSenChime = false;
    }

    public static Vec3 computeCameraWorldPos(float partialTick) {
        float t = (INSTANCE.elapsedTicks + partialTick) / 20.0F;
        var pose = PastRabbitEmbraceTimeline.sample(t, INSTANCE.lowSen);
        Vec3 base = INSTANCE.startEye.lerp(INSTANCE.rabbitFace, pose.forwardProgress());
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
        if (!playedBubble1 && t >= 0.45F) {
            playedBubble1 = true;
            player.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.50F, 0.78F);
        }
        if (!playedHeartbeat && t >= 1.65F) {
            playedHeartbeat = true;
            var beat = WonderlandSounds.HEARTBEAT_CLOSE.isPresent()
                    ? WonderlandSounds.HEARTBEAT_CLOSE.get() : SoundEvents.WARDEN_HEARTBEAT;
            player.playSound(beat, 0.46F, 0.88F);
        }
        if (lowSen && !playedLowSenChime && t >= 2.85F) {
            playedLowSenChime = true;
            var chime = WonderlandSounds.MUSIC_BOX_BROKEN.isPresent()
                    ? WonderlandSounds.MUSIC_BOX_BROKEN.get() : SoundEvents.AMETHYST_BLOCK_CHIME;
            player.playSound(chime, 0.34F, 0.82F);
        }
    }

    @Override
    public void camera(FirstPersonFrame frame, ViewportEvent.ComputeCameraAngles event) {
        if (!active) return;
        float t = (elapsedTicks + (float) event.getPartialTick()) / 20.0F;
        var pose = PastRabbitEmbraceTimeline.sample(t, lowSen);
        float blend = Mth.clamp(t / 0.75F, 0.0F, 1.0F);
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
        var pose = PastRabbitEmbraceTimeline.sample(t, lowSen);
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
        var pose = PastRabbitEmbraceTimeline.sample(t, lowSen);
        int w = frame.minecraft().getWindow().getGuiScaledWidth();
        int h = frame.minecraft().getWindow().getGuiScaledHeight();

        // Deep aqua-rose sunken warmth wash
        int warmA = (int) (Mth.clamp(pose.aquaWarmthAlpha(), 0.0F, 0.62F) * 145.0F);
        if (warmA > 0) {
            g.fillGradient(0, 0, w, h, (warmA << 24) | 0x0E2F3D, (warmA << 24) | 0x3D1E32);
        }

        // Delicate rising bubble glints along the edges
        if (pose.bubbleShimmer() > 0.08F) {
            int ba = (int) (pose.bubbleShimmer() * 115.0F);
            int bcol = (ba << 24) | 0xA8F0F8;
            for (int i = 0; i < 6; i++) {
                float px = ((i * 0.19F + 0.08F) % 0.92F) * w;
                float py = h - (((t * 0.28F + i * 0.17F) % 1.0F) * h);
                int sz = 2 + (i % 3);
                g.fill((int) px, (int) py, (int) px + sz, (int) py + sz, bcol);
            }
        }

        // Soft peaceful eyelids during forehead-to-forehead embrace
        int lidH = (int) (h * 0.43F * pose.eyelidClose());
        if (lidH > 1) {
            g.fill(0, 0, w, lidH, 0xF0081118);
            g.fill(0, h - lidH, w, h, 0xF0081118);
        }

        // Fleeting low-SEN delicate throat-suture stitch shimmer across bottom-center
        if (pose.sutureFlashAlpha() > 0.05F) {
            int sa = (int) (pose.sutureFlashAlpha() * 195.0F);
            int sc = (sa << 24) | 0x7CE8F5;
            int yLine = h / 2 + 12;
            g.fill(w / 2 - 48, yLine, w / 2 + 48, yLine + 1, sc);
            for (int dx = -40; dx <= 40; dx += 10) {
                g.fill(w / 2 + dx, yLine - 3, w / 2 + dx + 1, yLine + 4, sc);
            }
        }

        // Silent gesture caption during the peak closeness beat
        if (t >= 1.35F && t <= 3.55F) {
            Component caption = Component.translatable(lowSen
                    ? "cinematic.twilight_wonderland.past_rabbit.embrace_low"
                    : "cinematic.twilight_wonderland.past_rabbit.embrace");
            int ta = (int) (Mth.clamp(Math.min((t - 1.35F) * 2.8F, (3.55F - t) * 2.8F), 0.0F, 1.0F) * 235.0F);
            if (ta > 12) {
                g.drawCenteredString(frame.minecraft().font, caption, w / 2, h - 38,
                        (ta << 24) | (lowSen ? 0xFFAEEEF5 : 0xFFE8FAFD));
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
