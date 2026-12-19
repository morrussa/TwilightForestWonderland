package dev.twilightwonderland.cognitive;

import dev.twilightwonderland.combat.lich.LichAction;

/** The painter is a momentary perception of the pinned player, never a world-state change. */
public final class LichCognitivePerception {
    public static final String ANIM_IDLE = "animation.lich_painter.idle";
    public static final String ANIM_PAINT = "animation.lich_painter.paint_loop";
    public static final String ANIM_SIDE_GLANCE = "animation.lich_painter.side_glance";
    public static final String ANIM_STAGGER_KNEEL = "animation.lich_painter.stagger_kneel";
    public static final String ANIM_PHASE_ECHO = "animation.lich_painter.phase_echo";
    public static final String ANIM_GRAB_GAZE = "animation.lich_painter.grab_gaze";
    public static final String ANIM_DEATH_KNEEL = "animation.lich_painter.death_kneel_dissolve";

    public static double studioTriggerRadius(SenTier tier) {
        return tier == SenTier.LOW ? 5.5D : 7.5D;
    }

    public record GrabBlinkState(float eyelidClose, boolean showPainter) {
        public static final GrabBlinkState NONE = new GrabBlinkState(0.0F, false);
    }

    /**
     * Use the victim's WALK clock, not the looping animation or the earlier teleport.
     * The lids flutter partly open for three ticks, hiding both swaps at full closure.
     * Even the shortest approach (16 ticks) finishes this blink before the sword plant.
     */
    public static GrabBlinkState evaluateGrabWalkBlink(float walkTicks) {
        if (walkTicks <= 6.0F || walkTicks >= 15.0F) {
            return GrabBlinkState.NONE;
        }
        if (walkTicks < 9.0F) {
            return new GrabBlinkState(smoothstep((walkTicks - 6.0F) / 3.0F), false);
        }
        if (walkTicks < 12.0F) {
            float fromCenter = Math.abs(walkTicks - 10.5F) / 1.5F;
            return new GrabBlinkState(0.28F + 0.72F * smoothstep(fromCenter), true);
        }
        return new GrabBlinkState(smoothstep((15.0F - walkTicks) / 3.0F), false);
    }

    public static CognitiveFormMode formFor(LichAction action, boolean shadowClone, GrabBlinkState localBlink) {
        return action == LichAction.GRAB_SLOW_WALK && !shadowClone && localBlink.showPainter()
                ? CognitiveFormMode.HUMAN_ONLY : CognitiveFormMode.BEAST_ONLY;
    }

    private static float smoothstep(float x) {
        return x * x * (3.0F - 2.0F * x);
    }

    private LichCognitivePerception() {
    }
}
