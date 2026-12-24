package dev.twilightwonderland.client.grapple;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.client.companion.PocketWatchPresentation;
import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.client.firstperson.FirstPersonLayer;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.grapple.HatterGrappleHookItem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import org.joml.Vector3f;

import java.util.EnumSet;
import java.util.Set;

import static dev.twilightwonderland.client.firstperson.FirstPersonItemRenderer.part;
import static dev.twilightwonderland.client.firstperson.FirstPersonItemRenderer.wrist;
import static dev.twilightwonderland.client.firstperson.FirstPersonChannel.*;

/** The wrist, both drums, the receiver and the line guide share one forearm space. */
public final class GrappleHandRenderer implements FirstPersonLayer {
    public static final GrappleHandRenderer INSTANCE = new GrappleHandRenderer();
    private static final Set<FirstPersonChannel> AIM = Set.of(HANDS, HUD);
    private static final Set<FirstPersonChannel> IMPULSE = EnumSet.of(HANDS, HUD, CAMERA, FOV);
    private float equip, swing;
    private boolean holding, animated;

    @Override
    public void prepare(FirstPersonFrame frame) {
        holding = HatterGrappleHookItem.heldHand(frame.player()) != null;
        animated = frame.firstPerson() && holding && WonderlandClientConfig.customFirstPersonAnimationsEnabled();
    }

    @Override
    public void tick(FirstPersonFrame frame) {
        if (!holding) equip = swing = 0;
    }

    private HarpoonMotion sample(float pt) {
        var e = GrappleClientState.localEntry();
        return e == null ? HarpoonMotion.REST : e.motion(pt);
    }

    @Override
    public Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        if (!animated) return holding || GrappleClientState.isLocalActive() ? Set.of(HUD) : Set.of();
        var m = sample(frame.partialTick());
        return m.kick() != 0 || m.lock() != 0 ? IMPULSE : AIM;
    }

    @Override
    public void camera(FirstPersonFrame frame, ViewportEvent.ComputeCameraAngles event) {
        var m = sample(frame.partialTick());
        float side = frame.player().getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        if (HatterGrappleHookItem.heldHand(frame.player()) == InteractionHand.OFF_HAND) side = -side;
        event.setPitch(event.getPitch() - frame.effectScale() * (1.55F * m.kick() - .52F * m.lock()));
        event.setRoll(event.getRoll() + frame.effectScale() * side * (.82F * m.kick() - .45F * m.lock()));
    }

    @Override
    public void fov(FirstPersonFrame frame, ViewportEvent.ComputeFov event) {
        var m = sample(frame.partialTick());
        event.setFOV(event.getFOV() + frame.effectScale() * (2.2F * m.kick() - .75F * m.lock()));
    }

    @Override
    public void hud(FirstPersonFrame frame, GuiGraphics gui) {
        GrappleHudOverlay.draw(frame, gui);
    }

    private void forearm(PoseStack pose, FirstPersonFrame frame, float side, HarpoonMotion m) {
        var window = frame.minecraft().getWindow();
        float aspect = window.getWidth() / (float)Math.max(1, window.getHeight());
        float fit = Mth.clamp(aspect * .68F, .59F, 1);
        float t = frame.player().tickCount + frame.partialTick();
        float seat = GrappleClientState.modeTilt(frame.partialTick());
        float lean = m.load(), kick = m.kick(), lock = m.lock();
        float breath = Mth.sin(t * .092F) * .006F * (1 - lean);
        pose.translate(side * fit * (.443F - .108F * lean - .052F * swing - .025F * seat),
                -.428F - equip * .56F + .052F * lean + breath + .05F * swing - .022F * lock,
                -.706F + .148F * kick - .112F * lean + .075F * lock);
        pose.mulPose(Axis.YP.rotationDegrees(side * (13 + swing * 13 - lean * 5)));
        pose.mulPose(Axis.XP.rotationDegrees(4 + kick * 8 - lock * 4 + swing * 10 + lean * 1.5F));
        pose.mulPose(Axis.ZP.rotationDegrees(side * (14 - 30 * seat + 9 * kick - 12 * lean - 8 * lock)));
        float size = .84F * fit;
        pose.scale(size, size, size);
    }

    Vector3f outlet(FirstPersonFrame frame, boolean right) {
        PoseStack pose = new PoseStack();
        forearm(pose, frame, right ? 1 : -1, sample(frame.partialTick()));
        return pose.last().pose().transformPosition(new Vector3f(0, 3.32F / 16, -5.17F / 16));
    }

    @Override
    public boolean hands(FirstPersonFrame frame, RenderHandEvent event) {
        var stack = event.getItemStack();
        if (!(stack.getItem() instanceof HatterGrappleHookItem)) {
            return PocketWatchPresentation.INSTANCE.hands(frame, event);
        }
        if (!GrappleModels.available(frame.minecraft().getModelManager())) return false;
        var player = frame.player();
        HumanoidArm arm = event.getHand() == InteractionHand.MAIN_HAND
                ? player.getMainArm() : player.getMainArm().getOpposite();
        boolean right = arm == HumanoidArm.RIGHT;
        float pt = event.getPartialTick();
        var e = GrappleClientState.localEntry();
        boolean owner = e != null && right == e.rightArm;
        HarpoonMotion m = owner ? sample(pt) : HarpoonMotion.REST;
        equip = event.getEquipProgress();
        swing = Mth.sin(Mth.sqrt(event.getSwingProgress()) * Mth.PI);
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            forearm(pose, frame, right ? 1 : -1, m);
            pose.pushPose();
            // wrist() anchors the very end of the skin at y=0; the sleeve runs back along -Y.
            pose.translate(0, 0, -2.38F / 16);
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            wrist(pose, event, player, arm);
            pose.popPose();
            part(pose, event, stack, GrappleModels.CHASSIS);
            pose.pushPose();
            pose.rotateAround(Axis.YP.rotationDegrees(GrappleClientState.winchAngle(pt) - 165 * m.flight()),
                    0, 4.15F / 16, 2.88F / 16);
            part(pose, event, stack, GrappleModels.REEL);
            pose.popPose();
            pose.pushPose();
            // Swap only the winding key. Negative scale would reverse the winding of every baked quad.
            if (!right) pose.rotateAround(Axis.YP.rotationDegrees(180), 0, 0, 1.72F / 16);
            pose.rotateAround(Axis.XP.rotationDegrees(GrappleClientState.spoolAngle(pt) - m.flight() * 110),
                    -2.64F / 16, .63F / 16, 1.72F / 16);
            part(pose, event, stack, GrappleModels.SPOOL);
            pose.popPose();
            if (!owner || !e.deployed(pt)) {
                pose.translate(0, 0, m.lock() * .038F);
                part(pose, event, stack, GrappleModels.CLAW);
            }
        } finally {
            pose.popPose();
        }
        return true;
    }

    @Override
    public void reset() {
        holding = animated = false;
        equip = swing = 0;
    }

    private GrappleHandRenderer() {}
}
