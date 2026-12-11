package dev.twilightwonderland.client.item;

import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.client.firstperson.FirstPersonLayer;
import dev.twilightwonderland.client.revolver.GunAttachmentClient;
import dev.twilightwonderland.combat.revolver.Cartridge;
import dev.twilightwonderland.combat.revolver.RevolverItem;
import dev.twilightwonderland.config.WonderlandClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Set;

public final class RevolverReloadPresentation implements FirstPersonLayer {
    public static final RevolverReloadPresentation INSTANCE = new RevolverReloadPresentation();
    private final RevolverSelfEffects selfEffects = new RevolverSelfEffects();
    private Draw main, off;
    private InteractionHand active;
    private boolean spareEmpty;
    private RevolverRecoil.Camera kick = RevolverRecoil.Camera.REST;
    private RevolverSelfEffects.Sample selfSample = RevolverSelfEffects.Sample.REST;
    private float selfInward;

    void onSelfShot(Cartridge cartridge, float side) {
        selfEffects.trigger(cartridge, side);
    }

    public void begin(LocalPlayer player, ItemStack mainStack, ItemStack offStack, float partialTick) {
        end();
        if (!(mainStack.getItem() instanceof RevolverItem || offStack.getItem() instanceof RevolverItem)
                || !WonderlandClientConfig.customFirstPersonAnimationsEnabled()
                || !(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer)) return;
        main = prepare(player, InteractionHand.MAIN_HAND, mainStack, partialTick);
        off = prepare(player, InteractionHand.OFF_HAND, offStack, partialTick);
        if (main == null && off == null) return;
        if (off != null && off.frame.reload().using()) active = InteractionHand.OFF_HAND;
        else if (main != null && main.frame.reload().animated()) active = InteractionHand.MAIN_HAND;
        else if (off != null && off.frame.reload().animated()) active = InteractionHand.OFF_HAND;
        spareEmpty = (active == InteractionHand.OFF_HAND || main == null ? mainStack : offStack).isEmpty();
    }

    @Nullable
    private static Draw prepare(LocalPlayer player, InteractionHand hand, ItemStack stack, float partialTick) {
        var frame = FirearmPose.capture(player, hand, stack, partialTick);
        if (frame == null) return null;
        var parts = RevolverHandEffects.parts(stack);
        return parts == null ? null : new Draw(frame, parts);
    }

    @Override
    public void prepare(FirstPersonFrame frame) {
        kick = RevolverRecoil.Camera.REST;
        selfSample = RevolverSelfEffects.Sample.REST;
        selfInward = 0.0F;
        if (!frame.firstPerson() || !WonderlandClientConfig.customFirstPersonAnimationsEnabled()) return;
        LocalPlayer player = frame.player();
        selfInward = GunAttachmentClient.selfPose(player, InteractionHand.MAIN_HAND, frame.partialTick());
        float time = player.level().getGameTime() % 256 + frame.partialTick();
        selfSample = selfEffects.sample(selfInward, frame.partialTick(), frame.effectScale(), time);
        if (player.isUsingItem() || frame.effectScale() <= 0.0F) return;
        // Sum both hands' confirmed kicks so dual-wielding never snaps when alternating shots.
        kick = FirearmPose.cameraKick(player, frame.partialTick(), frame.effectScale());
    }

    @Override
    public void tick(FirstPersonFrame frame) {
        float inward = GunAttachmentClient.selfPose(frame.player(), InteractionHand.MAIN_HAND, 0.0F);
        selfEffects.tick(inward);
    }

    @Override
    public void audioTick(FirstPersonFrame frame, boolean ownsAudio) {
        float inward = GunAttachmentClient.selfPose(frame.player(), InteractionHand.MAIN_HAND, 0.0F);
        selfEffects.audioTick(frame.player(), inward, ownsAudio);
    }

    @Override
    public Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        boolean wantAudio = selfEffects.wantsAudio(selfInward);
        if (active == null && !kick.moving() && !selfSample.hasCamera() && !selfSample.hasFov()
                && !selfSample.hasOverlay() && !wantAudio) {
            return Set.of();
        }
        var claimed = EnumSet.noneOf(FirstPersonChannel.class);
        if (active != null) claimed.add(FirstPersonChannel.HANDS);
        if (kick.moving() || selfSample.hasCamera()) claimed.add(FirstPersonChannel.CAMERA);
        if (Math.abs(kick.fov()) > 0.001F || selfSample.hasFov()) claimed.add(FirstPersonChannel.FOV);
        if (selfSample.hasOverlay()) claimed.add(FirstPersonChannel.OVERLAY);
        if (wantAudio) claimed.add(FirstPersonChannel.AUDIO);
        return claimed;
    }

    @Override
    public void camera(FirstPersonFrame frame, ViewportEvent.ComputeCameraAngles event) {
        float pitch = (kick.moving() ? -kick.pitch() : 0.0F) + selfSample.camPitch();
        float yaw = (kick.moving() ? kick.yaw() : 0.0F) + selfSample.camYaw();
        float roll = (kick.moving() ? kick.roll() : 0.0F) + selfSample.camRoll();
        if (pitch == 0.0F && yaw == 0.0F && roll == 0.0F) return;
        event.setPitch(event.getPitch() + pitch);
        event.setYaw(event.getYaw() + yaw);
        event.setRoll(event.getRoll() + roll);
    }

    @Override
    public void fov(FirstPersonFrame frame, ViewportEvent.ComputeFov event) {
        float delta = kick.fov() + selfSample.fovOffset();
        if (Math.abs(delta) <= 0.001F) return;
        event.setFOV(event.getFOV() + delta);
    }

    @Override
    public void overlay(FirstPersonFrame frame, GuiGraphics gui) {
        if (!selfSample.hasOverlay() || !frame.firstPerson()) return;
        var window = frame.minecraft().getWindow();
        float time = frame.player().level().getGameTime() % 256 + frame.partialTick();
        RevolverSelfEffects.renderOverlay(gui, window.getGuiScaledWidth(), window.getGuiScaledHeight(), selfSample, time);
    }

    @Override
    public boolean hands(FirstPersonFrame frame, RenderHandEvent event) {
        if (active == null) return false;
        if (event.getHand() != active) return !frame.player().isInvisible();
        return draw(frame, event, true);
    }

    // An idle gun does not claim the other item's channel (e.g. the pocket watch wheel).
    public boolean idleHands(FirstPersonFrame frame, RenderHandEvent event) {
        if (active != null || main == null && off == null) return false;
        if (draw(frame, event, spareEmpty)) return true;
        return spareEmpty && event.getItemStack().isEmpty() && !frame.player().isInvisible();
    }

    private boolean draw(FirstPersonFrame frame, RenderHandEvent event, boolean support) {
        Draw draw = event.getHand() == InteractionHand.MAIN_HAND ? main : off;
        if (draw == null || draw.frame.stack() != event.getItemStack()) return false;
        RevolverHandEffects.render(draw.frame, draw.parts, frame.player(), event, support, spareEmpty);
        return true;
    }

    public void end() {
        main = off = null;
        active = null;
        spareEmpty = false;
    }

    @Override
    public void reset() {
        end();
        kick = RevolverRecoil.Camera.REST;
        selfSample = RevolverSelfEffects.Sample.REST;
        selfInward = 0.0F;
        selfEffects.reset();
        FirearmPose.reset();
    }

    private record Draw(FirearmPose.HandFrame frame, RevolverHandEffects.Parts parts) {}

    private RevolverReloadPresentation() {}
}
