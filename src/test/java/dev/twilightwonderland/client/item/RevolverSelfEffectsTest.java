package dev.twilightwonderland.client.item;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RevolverSelfEffectsTest {
    private static final float EPSILON = 0.001F;

    @Test
    void aimingInwardBuildsTensionTunnelWithoutBlood() {
        var idle = RevolverSelfEffects.evaluate(0.0F, false, false, -1.0F, 0.0F, 1.0F, 1.0F, 0.0F);
        assertFalse(idle.hasOverlay());
        assertFalse(idle.hasCamera());
        assertFalse(idle.hasFov());

        var aimed = RevolverSelfEffects.evaluate(1.0F, false, false, -1.0F, 0.0F, 1.0F, 1.0F, 10.0F);
        assertTrue(aimed.hasOverlay());
        assertTrue(aimed.vignetteAlpha() > 0.4F);
        assertEquals(0.0F, aimed.bloodAlpha(), EPSILON);
        assertTrue(aimed.fovOffset() < -4.0F, "inward aim must tighten FOV into tunnel vision");
    }

    @Test
    void liveSelfShotProducesBlindingFlashBloodSplatterBlackoutAndViolentWhip() {
        var impact = RevolverSelfEffects.evaluate(1.0F, true, true, 1.0F, 1.0F, 1.0F, 1.0F, 20.0F);
        assertTrue(impact.live());
        assertTrue(impact.flashAlpha() > 0.7F);
        assertTrue(impact.camPitch() < -10.0F && impact.camRoll() > 12.0F);
        assertTrue(impact.fovOffset() < -8.0F);

        var trauma = RevolverSelfEffects.evaluate(0.5F, true, true, 3.0F, 1.0F, 1.0F, 1.0F, 23.0F);
        assertTrue(trauma.blackoutAlpha() > 0.5F);
        assertTrue(trauma.bloodAlpha() > 0.7F);

        var dripping = RevolverSelfEffects.evaluate(0.0F, true, true, 24.0F, 1.0F, 1.0F, 1.0F, 44.0F);
        assertTrue(dripping.bloodAlpha() > 0.6F);
        assertTrue(dripping.dripProgress() > 0.35F);

        var scatter = RevolverSelfEffects.evaluate(0.5F, true, true, 1.5F, 1.38F, 1.0F, 1.0F, 21.5F);
        assertTrue(Math.abs(scatter.camRoll()) > Math.abs(impact.camRoll()));

        var settled = RevolverSelfEffects.evaluate(0.0F, true, true, RevolverSelfEffects.LIVE_TICKS, 1.0F, 1.0F, 1.0F, 88.0F);
        assertEquals(0.0F, settled.bloodAlpha(), EPSILON);
        assertEquals(0.0F, settled.blackoutAlpha(), EPSILON);
    }

    @Test
    void blankSelfShotFlinchesAndFlashesWithoutBloodOrBlackout() {
        var flash = RevolverSelfEffects.evaluate(1.0F, true, false, 0.8F, 0.75F, 1.0F, 1.0F, 10.0F);
        assertFalse(flash.live());
        assertTrue(flash.flashAlpha() > 0.35F);
        assertEquals(0.0F, flash.bloodAlpha(), EPSILON);
        assertEquals(0.0F, flash.blackoutAlpha(), EPSILON);
        assertTrue(flash.camPitch() < -3.0F && flash.camRoll() > 4.0F);
    }
}
