package dev.twilightwonderland.client.item;

import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.client.firstperson.FirstPersonLayer;
import dev.twilightwonderland.combat.revolver.RevolverItem;
import dev.twilightwonderland.config.WonderlandClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

public final class RevolverReloadPresentation implements FirstPersonLayer {
    public static final RevolverReloadPresentation INSTANCE = new RevolverReloadPresentation();
    private static final Set<FirstPersonChannel> HANDS = Set.of(FirstPersonChannel.HANDS);
    private static final Set<FirstPersonChannel> CAMERA = Set.of(FirstPersonChannel.CAMERA);
    private Draw main, off;
    private InteractionHand active;
    private boolean spareEmpty;
    private InteractionHand kickHand;
    private float kickAge;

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
        kickHand = null;
        if (!frame.firstPerson() || !WonderlandClientConfig.customFirstPersonAnimationsEnabled()
                || frame.player().isUsingItem() || frame.effectScale() <= 0.0F) return;
        // The camera pass precedes the hand pass. Use the same confirmed shot clock, even with two guns.
        float mainAge = FirearmPose.shotAge(frame.player(), InteractionHand.MAIN_HAND, frame.partialTick());
        float offAge = FirearmPose.shotAge(frame.player(), InteractionHand.OFF_HAND, frame.partialTick());
        kickAge = Math.min(mainAge, offAge);
        if (kickAge < RevolverRecoil.SETTLE_TICKS) kickHand = mainAge <= offAge ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
    }

    @Override
    public Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        if (active != null) return HANDS;
        return kickHand != null ? CAMERA : Set.of();
    }

    @Override
    public void camera(FirstPersonFrame frame, ViewportEvent.ComputeCameraAngles event) {
        if (kickHand == null) return;
        LocalPlayer player = frame.player();
        ItemStack stack = player.getItemInHand(kickHand);
        if (!(stack.getItem() instanceof RevolverItem revolver)) return;
        float side = (player.getMainArm() == HumanoidArm.RIGHT) == (kickHand == InteractionHand.MAIN_HAND) ? 1.0F : -1.0F;
        var kick = RevolverRecoil.camera(kickAge, revolver.tuning(stack).recoil() * frame.effectScale());
        event.setPitch(event.getPitch() - kick.pitch());
        event.setYaw(event.getYaw() + side * kick.yaw());
        event.setRoll(event.getRoll() + side * kick.roll());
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
        kickHand = null;
        FirearmPose.reset();
    }

    private record Draw(FirearmPose.HandFrame frame, RevolverHandEffects.Parts parts) {}

    private RevolverReloadPresentation() {}
}
