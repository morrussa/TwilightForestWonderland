package dev.twilightwonderland.client.companion;

import dev.twilightwonderland.client.companion.PocketWatchCommandWheel.Sector;
import dev.twilightwonderland.client.companion.PocketWatchCommandWheel.WatchGesture;
import dev.twilightwonderland.client.companion.PocketWatchMotion.AudioCue;
import dev.twilightwonderland.client.companion.PocketWatchMotion.Decision;
import dev.twilightwonderland.client.companion.PocketWatchMotion.Phase;
import dev.twilightwonderland.client.companion.PocketWatchMotion.SoundKind;
import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.client.firstperson.FirstPersonLayer;
import dev.twilightwonderland.client.lake.PastWatchClient;
import dev.twilightwonderland.client.timestop.ClientTimeStopState;
import dev.twilightwonderland.companion.PocketWatchSounds;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.lake.PastRabbitLogic;
import dev.twilightwonderland.lake.PastWatchItem;
import dev.twilightwonderland.lake.PastWatchTarget;
import dev.twilightwonderland.lake.WonderlandLakeContent;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderHandEvent;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Presents the existing wheel/drag state without owning either input or companion decisions. */
public final class PocketWatchPresentation implements FirstPersonLayer {
    public static final PocketWatchPresentation INSTANCE = new PocketWatchPresentation();
    private static final Set<FirstPersonChannel> HANDS = Set.of(FirstPersonChannel.HANDS);
    private static final Set<FirstPersonChannel> HANDS_AND_AUDIO = EnumSet.of(FirstPersonChannel.HANDS, FirstPersonChannel.AUDIO);
    private final Map<InteractionHand, Grip> grips = new EnumMap<>(InteractionHand.class);
    private final PocketWatchMotion.Feedback feedback = new PocketWatchMotion.Feedback();
    private final PocketWatchLocomotion locomotion = new PocketWatchLocomotion();
    private final PastWatchMotion past = new PastWatchMotion();
    @Nullable private WatchGesture feedbackGesture;
    @Nullable private InteractionHand lockedRattleHand;

    long submit(WatchGesture gesture, Sector sector) {
        feedbackGesture = gesture;
        lockedRattleHand = null;
        return feedback.begin(sector.dialAngle());
    }

    void finish(WatchGesture gesture, Sector sector, Phase outcome) {
        feedbackGesture = gesture;
        lockedRattleHand = null;
        feedback.finish(sector.dialAngle(), outcome);
    }

    void rattleLocked(InteractionHand hand) {
        feedbackGesture = null;
        lockedRattleHand = hand;
        feedback.finish(restingSector().dialAngle(), Phase.LOCKED);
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
        lockedRattleHand = null;
        feedback.clear();
    }

    @Nullable
    PocketWatchMotion.Pose samplePose(InteractionHand hand, float partialTick) {
        Grip grip = grips.get(hand);
        return grip == null ? null : grip.motion().sample(partialTick);
    }

    @Override
    public void prepare(FirstPersonFrame frame) {
        if (feedbackGesture != null && !feedbackGesture.isValid(frame.minecraft())) clearFeedback();
        if (!WonderlandClientConfig.customFirstPersonAnimationsEnabled()) {
            grips.clear();
            return;
        }
        // Keep grips alive across third-person (F5) camera toggles so Time Stop ticking & lid state never reset!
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
        if (!WonderlandClientConfig.customFirstPersonAnimationsEnabled()) return Set.of();
        for (Grip grip : grips.values()) {
            if (grip.motion().hasPendingCues()) return HANDS_AND_AUDIO;
        }
        // Always claim HANDS when custom FP animations are enabled so lowering an unequipped watch never flashes a 2D sprite
        return frame.firstPerson() ? HANDS : Set.of();
    }

    @Override
    public void tick(FirstPersonFrame frame) {
        feedback.tick();
        Decision response = feedback.decision();
        if (response == null) {
            feedbackGesture = null;
            lockedRattleHand = null;
        }
        var player = frame.player();
        boolean holdingPast = PastWatchTarget.holding(player);
        boolean listening = holdingPast && player.getCooldowns().getCooldownPercent(
                WonderlandLakeContent.PAST_WATCH.get(), 0)
                > 1.0F - 20.0F / PastRabbitLogic.PAST_WATCH_COOLDOWN_TICKS;
        past.tick(holdingPast && PastWatchClient.rewinding(), listening);
        if (grips.isEmpty() && !holdingPast) return;
        locomotion.tick(frame.player());
        if (grips.isEmpty()) return;

        Sector rest = restingSector();
        var preview = PocketWatchCommandWheel.preview(frame.minecraft());
        boolean stoppingTime = ClientCompanionState.isEmbodiedAsRabbit()
                && ClientTimeStopState.isLocalPlayerStoppingTime();
        for (var entry : grips.entrySet()) {
            InteractionHand hand = entry.getKey();
            Decision decision;
            if (stoppingTime) {
                decision = new Decision(Phase.TIME_STOP_SPIN, rest.dialAngle(), true, 0L);
            } else if (preview != null && preview.hand() == hand) {
                Sector sector = preview.sector() == null ? rest : preview.sector();
                decision = new Decision(preview.phase(), sector.dialAngle(), preview.deploying(), preview.eventId());
            } else if (response != null
                    && ((feedbackGesture != null && feedbackGesture.hand() == hand)
                    || (lockedRattleHand == hand && response.phase() == Phase.LOCKED))) {
                decision = response;
            } else {
                decision = new Decision(Phase.REST, rest.dialAngle());
            }
            entry.getValue().motion().tick(decision);
        }
    }

    @Override
    public void audioTick(FirstPersonFrame frame, boolean ownsAudio) {
        if (grips.isEmpty()) return;
        var player = frame.player();
        for (Grip grip : grips.values()) {
            var cues = grip.motion().drainCues();
            if (!ownsAudio || cues.isEmpty()) continue;
            for (AudioCue cue : cues) {
                SoundEvent sound = soundFor(cue.kind());
                if (sound != null) {
                    player.playSound(sound, cue.volume(), cue.pitch());
                }
            }
        }
    }

    @Nullable
    private static SoundEvent soundFor(SoundKind kind) {
        return switch (kind) {
            case OPEN -> PocketWatchSounds.OPEN.isPresent() ? PocketWatchSounds.OPEN.get() : null;
            case CLOSE -> PocketWatchSounds.CLOSE.isPresent() ? PocketWatchSounds.CLOSE.get() : null;
            case TICK -> PocketWatchSounds.TICK.isPresent() ? PocketWatchSounds.TICK.get() : null;
            case LOCK -> PocketWatchSounds.LOCK.isPresent() ? PocketWatchSounds.LOCK.get() : null;
            case CONFIRM -> PocketWatchSounds.CONFIRM.isPresent() ? PocketWatchSounds.CONFIRM.get() : null;
            case REJECT -> PocketWatchSounds.REJECT.isPresent() ? PocketWatchSounds.REJECT.get() : null;
        };
    }

    private static Sector restingSector() {
        if (!ClientCompanionState.isContractEquipped()) return Sector.TOGGLE;
        return ClientCompanionState.activeFocus() != null ? Sector.FOCUS : Sector.forTask(ClientCompanionState.currentTask());
    }

    @Override
    public boolean hands(FirstPersonFrame frame, RenderHandEvent event) {
        if (!frame.firstPerson() || !WonderlandClientConfig.customFirstPersonAnimationsEnabled()) return false;
        if (event.getItemStack().getItem() instanceof PastWatchItem) {
            float tick = event.getPartialTick();
            var pose = past.sample(tick, frame.player().tickCount + tick);
            return PocketWatchHandRenderer.render(event, frame.player(), pose,
                    locomotion.sample(frame.player(), tick, pose.lift()));
        }
        if (!event.getItemStack().is(WonderlandItems.RABBIT_POCKET_WATCH.get())) return false;
        Grip grip = grips.get(event.getHand());
        PocketWatchMotion.Pose pose = grip != null
                ? grip.motion().sample(event.getPartialTick())
                : new PocketWatchMotion.Pose(0.0F, 0.0F, restingSector().dialAngle(), 0.0F, 0.0F, 0.0F, 0.0F, PocketWatchMotion.Signal.IDLE);
        PocketWatchLocomotion.Pose sway = locomotion.sample(frame.player(), event.getPartialTick(), pose.lift());
        return PocketWatchHandRenderer.render(event, frame.player(), pose, sway);
    }

    @Override
    public void reset() {
        grips.clear();
        clearFeedback();
        past.reset();
        locomotion.reset();
    }

    private record Grip(ItemStack stack, int slot, PocketWatchMotion motion) {}

    private PocketWatchPresentation() {}
}
