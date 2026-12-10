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
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderHandEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

public final class RevolverReloadPresentation implements FirstPersonLayer {
    public static final RevolverReloadPresentation INSTANCE = new RevolverReloadPresentation();
    private static final Set<FirstPersonChannel> HANDS = Set.of(FirstPersonChannel.HANDS);
    private Draw main, off;
    private InteractionHand active;
    private boolean spareEmpty;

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
    public Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        return active != null ? HANDS : Set.of();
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
        FirearmPose.reset();
    }

    private record Draw(FirearmPose.HandFrame frame, RevolverHandEffects.Parts parts) {}

    private RevolverReloadPresentation() {}
}
