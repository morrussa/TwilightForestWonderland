package dev.twilightwonderland.client.firstperson;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.bond.BondScene;
import dev.twilightwonderland.client.companion.RabbitHugCinematicClient;
import dev.twilightwonderland.client.guillotine.GuillotineCinematicClient;
import dev.twilightwonderland.client.item.DealerScene;
import dev.twilightwonderland.client.lake.PastRabbitStrangleCinematicClient;
import dev.twilightwonderland.client.lich.LichGrabCinematicClient;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderBlockScreenEffectEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.EnumSet;
import java.util.Set;

/** Shared first-person lifecycle for the two voluntary close-ups. Entity data owns release/abort. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public abstract class BondCinematic<T extends Mob & BondScene.Actor> implements FirstPersonLayer {
    private static final Set<FirstPersonChannel> CHANNELS = EnumSet.allOf(FirstPersonChannel.class);
    private static BondCinematic<?> current;
    private LocalPlayer viewer;
    private CameraType savedCamera;
    private float startYaw, startPitch;
    private int duration, waiting;
    protected T actor;
    protected boolean lowSen;
    protected int ticks;

    protected abstract BondSceneView view(float seconds);

    protected final void begin(T target, Vec3 origin, boolean low, int durationTicks) {
        Minecraft mc = Minecraft.getInstance();
        if (current != null || mc.player == null || mc.getCameraEntity() != mc.player || mc.player.isSpectator()
                || !mc.player.isAlive() || !target.isAlive() || target.distanceToSqr(origin) > 4
                || target.distanceToSqr(mc.player) > 25 || otherScene()) return;
        current = this;
        actor = target;
        viewer = mc.player;
        lowSen = low;
        duration = durationTicks;
        ticks = waiting = 0;
        startYaw = viewer.getYRot();
        startPitch = viewer.getXRot();
        savedCamera = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON);
    }

    private static boolean otherScene() {
        return GuillotineCinematicClient.isActive() || RabbitHugCinematicClient.isActive()
                || PastRabbitStrangleCinematicClient.isActive() || LichGrabCinematicClient.isActive()
                || DealerScene.atTable();
    }

    public static boolean isLockingInput() { return current != null; }
    public final boolean owns(T target) { return actor == target && target.inBondScene(); }
    protected final float seconds(float pt) { return (ticks + pt) / 20F; }

    @Override
    public final Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        return actor == null ? Set.of() : CHANNELS;
    }

    @Override
    public final void tick(FirstPersonFrame frame) {
        if (actor == null) return;
        Minecraft mc = frame.minecraft();
        if (viewer != frame.player() || viewer.isSpectator() || viewer.isPassenger() || viewer.isSleeping()
                || mc.getCameraEntity() != viewer || actor.level() != mc.level || !actor.isAlive()
                || actor.isRemoved() || mc.level.getEntity(actor.getId()) != actor
                || actor.distanceToSqr(viewer) > 25 || otherScene()) {
            reset();
            return;
        }
        // Custom start can arrive just ahead of the vanilla tracked-data update.
        if (!actor.inBondScene()) {
            if (ticks != 0 || ++waiting > 8) reset();
            return;
        }
        if (++ticks >= duration) {
            reset();
            return;
        }
        if (!mc.options.getCameraType().isFirstPerson()) mc.options.setCameraType(CameraType.FIRST_PERSON);
        BondScene.steady(viewer);
        restoreLook();
    }

    private void restoreLook() {
        viewer.setYRot(startYaw);
        viewer.setXRot(startPitch);
        viewer.yRotO = startYaw;
        viewer.xRotO = startPitch;
    }

    @Override
    public final void reset() {
        if (actor == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (viewer == mc.player && viewer.isAlive() && viewer.level() == mc.level) restoreLook();
        mc.options.setCameraType(savedCamera);
        actor = null;
        viewer = null;
        savedCamera = null;
        current = null;
    }

    protected final Vec3 cameraPosition(float pt) {
        Vec3 eye = viewer.getEyePosition(pt);
        if (!actor.inBondScene()) return eye;
        Vec3 desired = view(seconds(pt)).position(eye, actor.getPosition(pt), actor.sceneYaw());
        var hit = viewer.level().clip(new ClipContext(eye, desired, ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE, viewer));
        if (hit.getType() == HitResult.Type.MISS) return desired;
        double distance = Math.max(0, eye.distanceTo(hit.getLocation()) - 0.12);
        return eye.add(desired.subtract(eye).normalize().scale(distance));
    }

    @Override
    public final void camera(FirstPersonFrame frame, ViewportEvent.ComputeCameraAngles event) {
        if (!actor.inBondScene()) return;
        float pt = frame.partialTick();
        BondSceneView shot = view(seconds(pt));
        var angles = shot.angles(cameraPosition(pt), actor.getPosition(pt), actor.sceneYaw(), startYaw, startPitch);
        event.setYaw(angles.yaw());
        event.setPitch(angles.pitch());
        event.setRoll(shot.roll() * frame.effectScale());
    }

    @Override
    public final void fov(FirstPersonFrame frame, ViewportEvent.ComputeFov event) {
        if (!actor.inBondScene() || !event.usedConfiguredFov()) return;
        BondSceneView shot = view(seconds(frame.partialTick()));
        event.setFOV(Mth.lerp(shot.blend(), event.getFOV(), shot.fov()));
    }

    @Override
    public final boolean hands(FirstPersonFrame frame, RenderHandEvent event) {
        // The actual skin wrist renders with the actor, in the same depth buffer and FOV as the contact.
        return true;
    }

    protected final void caption(FirstPersonFrame frame, GuiGraphics gui, String key, float opacity, int rgb) {
        if (opacity < 0.05F || frame.minecraft().screen != null || frame.minecraft().options.hideGui) return;
        var font = frame.minecraft().font;
        var lines = font.split(Component.translatable(key), Math.max(80, gui.guiWidth() - 36));
        int center = gui.guiWidth() / 2;
        int y = gui.guiHeight() - 15 - lines.size() * (font.lineHeight + 2);
        int halfWidth = lines.stream().mapToInt(font::width).max().orElse(0) / 2 + 8;
        // A small backing only under the text; a pale glove or metallic cuff can move behind it.
        gui.fill(center - halfWidth, y - 4, center + halfWidth, gui.guiHeight() - 13,
                (Math.round(188 * opacity) << 24) | 0x0D101A);
        for (var line : lines) {
            gui.drawString(font, line, center - font.width(line) / 2, y, (Math.round(255 * opacity) << 24) | rgb, true);
            y += font.lineHeight + 2;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void blockOverlay(RenderBlockScreenEffectEvent event) {
        if (isLockingInput()) event.setCanceled(true);
    }
}
