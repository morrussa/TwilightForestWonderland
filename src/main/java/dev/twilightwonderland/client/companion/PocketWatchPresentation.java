package dev.twilightwonderland.client.companion;

import dev.twilightwonderland.client.companion.PocketWatchCommandWheel.Sector;
import dev.twilightwonderland.client.companion.PocketWatchCommandWheel.WatchGesture;
import dev.twilightwonderland.client.companion.PocketWatchMotion.Decision;
import dev.twilightwonderland.client.companion.PocketWatchMotion.Phase;
import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.client.firstperson.FirstPersonLayer;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderHandEvent;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

/** Presents the existing wheel/drag state without owning either input or companion decisions. */
public final class PocketWatchPresentation implements FirstPersonLayer {
    public static final PocketWatchPresentation INSTANCE = new PocketWatchPresentation();
    private static final Set<FirstPersonChannel> HANDS = Set.of(FirstPersonChannel.HANDS);
    private final Map<InteractionHand, Grip> grips = new EnumMap<>(InteractionHand.class);
    private final PocketWatchMotion.Feedback feedback = new PocketWatchMotion.Feedback();
    @Nullable private WatchGesture feedbackGesture;

    long submit(WatchGesture gesture, Sector sector) {
        feedbackGesture = gesture;
        return feedback.begin(sector.dialAngle());
    }

    void finish(WatchGesture gesture, Sector sector, Phase outcome) {
        feedbackGesture = gesture;
        feedback.finish(sector.dialAngle(), outcome);
    }

    void resolve(long requestId, boolean accepted) {
        if (feedbackGesture != null && feedbackGesture.isValid(Minecraft.getInstance())) {
            feedback.resolve(requestId, accepted);
        } else {
            clearFeedback();
        }
    }

    void clearFeedback() {
        feedbackGesture = null;
        feedback.clear();
    }

    @Override
    public void prepare(FirstPersonFrame frame) {
        if (feedbackGesture != null && !feedbackGesture.isValid(frame.minecraft())) clearFeedback();
        if (!frame.firstPerson() || !WonderlandClientConfig.customFirstPersonAnimationsEnabled()) {
            grips.clear();
            return;
        }
        var player = frame.player();
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (!stack.is(WonderlandItems.RABBIT_POCKET_WATCH.get())) {
                grips.remove(hand);
                continue;
            }
            int slot = hand == InteractionHand.MAIN_HAND ? player.getInventory().selected : -1;
            Grip grip = grips.get(hand);
            if (grip == null || grip.stack() != stack || grip.slot() != slot) {
                grips.put(hand, new Grip(stack, slot, new PocketWatchMotion(restingSector().dialAngle())));
            }
        }
    }

    @Override
    public Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        return grips.isEmpty() ? Set.of() : HANDS;
    }

    @Override
    public void tick(FirstPersonFrame frame) {
        feedback.tick();
        Decision response = feedback.decision();
        if (response == null) feedbackGesture = null;
        if (grips.isEmpty()) return;

        Sector rest = restingSector();
        var preview = PocketWatchCommandWheel.preview(frame.minecraft());
        for (var entry : grips.entrySet()) {
            InteractionHand hand = entry.getKey();
            Decision decision;
            if (preview != null && preview.hand() == hand) {
                Sector sector = preview.sector() == null ? rest : preview.sector();
                decision = new Decision(preview.phase(), sector.dialAngle());
            } else if (response != null && feedbackGesture != null && feedbackGesture.hand() == hand) {
                decision = response;
            } else {
                decision = new Decision(Phase.REST, rest.dialAngle());
            }
            entry.getValue().motion().tick(decision);
        }
    }

    private static Sector restingSector() {
        if (!ClientCompanionState.isContractEquipped()) return Sector.TOGGLE;
        return ClientCompanionState.activeFocus() != null ? Sector.FOCUS : Sector.forTask(ClientCompanionState.currentTask());
    }

    @Override
    public boolean hands(FirstPersonFrame frame, RenderHandEvent event) {
        Grip grip = grips.get(event.getHand());
        return grip != null && event.getItemStack().is(WonderlandItems.RABBIT_POCKET_WATCH.get())
                && PocketWatchHandRenderer.render(event, frame.player(), grip.motion().sample(event.getPartialTick()));
    }

    @Override
    public void reset() {
        grips.clear();
        clearFeedback();
    }

    private record Grip(ItemStack stack, int slot, PocketWatchMotion motion) {}

    private PocketWatchPresentation() {}
}
