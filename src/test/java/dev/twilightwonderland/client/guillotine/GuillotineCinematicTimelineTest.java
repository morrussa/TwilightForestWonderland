package dev.twilightwonderland.client.guillotine;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class GuillotineCinematicTimelineTest {
    @Test
    void walkSplineAscendsStepsAndSettlesInsideLunette() {
        var start = GuillotineCinematicTimeline.sampleMain(0.0F);
        var midClimb = GuillotineCinematicTimeline.sampleMain(2.0F);
        var lunette = GuillotineCinematicTimeline.sampleMain(4.5F);
        var bladeGaze = GuillotineCinematicTimeline.sampleMain(5.25F);

        assertTrue(start.localZ() < -2.5, "Sequence should begin in front of the lower step");
        assertTrue(midClimb.localY() > start.localY() + 0.25, "Player should climb onto the raised scaffold");
        assertTrue(lunette.localZ() < -0.35 && lunette.localZ() > -0.60, "Head must rest at the lunette front cradle");
        assertEquals(1.44, lunette.localY(), 0.05, "Eye height must align with the curved neck cradle");
        assertTrue(bladeGaze.pitchDeg() < -60.0F, "Upward gaze must frame the suspended blade overhead");
    }

    @Test
    void drowsyBlinksBlurAndSharpBlackCutAlignWithBladeDrop() {
        var blinkPeak = GuillotineCinematicTimeline.sampleMain(2.02F);
        var preDrop = GuillotineCinematicTimeline.sampleMain(5.45F);
        var flash = GuillotineCinematicTimeline.sampleMain(5.58F);
        var blackout = GuillotineCinematicTimeline.sampleMain(5.65F);

        assertTrue(blinkPeak.eyelidClose() > 0.90F, "Dissociative blink should nearly close the eyes");
        assertTrue(blinkPeak.blurStrength() > 0.50F, "Drowsy haze/blur should be clearly active");
        assertEquals(0.0F, preDrop.blackoutAlpha(), 1e-4F, "Screen stays visible as blade starts falling");
        assertTrue(flash.flashAlpha() > 0.5F, "Razor-cold flash must punctuate the final frame");
        assertEquals(1.0F, blackout.blackoutAlpha(), 1e-4F, "Hard cut to pure black right at blade impact");
    }

    @Test
    void overworldWakeUpOpensEyelidsAndClearsBlur() {
        var darkStart = GuillotineCinematicTimeline.sampleWakeUp(0.1F);
        var midWake = GuillotineCinematicTimeline.sampleWakeUp(1.0F);
        var awake = GuillotineCinematicTimeline.sampleWakeUp(GuillotineCinematicTimeline.WAKE_DURATION);

        assertEquals(1.0F, darkStart.blackoutAlpha(), 1e-4F);
        assertTrue(midWake.eyelidClose() < 0.85F && midWake.eyelidClose() > 0.05F);
        assertEquals(0.0F, awake.blackoutAlpha(), 1e-4F);
        assertEquals(0.0F, awake.eyelidClose(), 1e-4F);
        assertEquals(0.0F, awake.blurStrength(), 1e-4F);
        assertEquals(1.0F, awake.fovScale(), 1e-4F);
    }

    @Test
    void quickBlinkOpensAndClosesSmoothlyForRepeatVisits() {
        var start = GuillotineCinematicTimeline.sampleQuickBlink(0.0F);
        var mid = GuillotineCinematicTimeline.sampleQuickBlink(0.24F);
        var end = GuillotineCinematicTimeline.sampleQuickBlink(GuillotineCinematicTimeline.QUICK_BLINK_DURATION);

        assertEquals(0.0F, start.eyelidClose(), 1e-4F);
        assertEquals(1.0F, mid.eyelidClose(), 1e-4F);
        assertTrue(mid.blurStrength() > 0.35F);
        assertEquals(0.0F, end.eyelidClose(), 1e-4F);
        assertEquals(0.0F, end.blackoutAlpha(), 1e-4F);
    }
}
