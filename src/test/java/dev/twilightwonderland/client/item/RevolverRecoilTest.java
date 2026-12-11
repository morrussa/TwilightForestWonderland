package dev.twilightwonderland.client.item;

import dev.twilightwonderland.combat.revolver.Cartridge;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RevolverRecoilTest {
    private static final float EPSILON = 0.0001F;

    @Test
    void impulseStartsAtRestPeaksAtOneAndSettlesThroughACounterMotion() {
        for (float[] spring : new float[][]{{0.42F, 1.55F}, {0.55F, 1.90F}, {0.50F, 1.25F}}) {
            float damping = spring[0], frequency = spring[1];
            assertEquals(0.0F, RevolverRecoil.impulse(0.0F, damping, frequency), EPSILON);
            float peak = 0.0F;
            float lowest = 0.0F;
            for (float t = 0.0F; t < 8.0F; t += 0.01F) {
                float value = RevolverRecoil.impulse(t, damping, frequency);
                peak = Math.max(peak, value);
                lowest = Math.min(lowest, value);
            }
            assertEquals(1.0F, peak, 0.002F);
            assertTrue(lowest < -0.05F, "an underdamped kick must overshoot back past rest");
            assertTrue(Math.abs(RevolverRecoil.impulse(RevolverRecoil.SETTLE_TICKS, damping, frequency)) < 0.01F);
        }
    }

    @Test
    void everyChannelIsContinuousFromRestAndGoneWhenSettled() {
        assertEquals(RevolverRecoil.State.REST, RevolverRecoil.sample(-1.0F, 1.0F));
        assertEquals(RevolverRecoil.State.REST, RevolverRecoil.sample(Float.POSITIVE_INFINITY, 1.0F));
        assertEquals(RevolverRecoil.State.REST, RevolverRecoil.sample(0.0F, 0.0F));
        assertEquals(RevolverRecoil.State.REST, RevolverRecoil.sample(RevolverRecoil.SETTLE_TICKS, 1.0F));
        var first = RevolverRecoil.sample(0.0F, 1.0F);
        assertFalse(first.moving(), "the kick must start from the rest pose, not jump into it");
        var peak = RevolverRecoil.sample(0.8F, 1.0F);
        assertTrue(peak.pitch() > 25.0F && peak.back() > 0.05F && peak.rise() > 0.03F);
        // No channel may jump: every step has to stay far below its own amplitude.
        var previous = RevolverRecoil.sample(0.0F, 1.0F);
        for (float t = 0.05F; t < RevolverRecoil.SETTLE_TICKS; t += 0.05F) {
            var current = RevolverRecoil.sample(t, 1.0F);
            assertTrue(Math.abs(current.pitch() - previous.pitch()) < 8.0F, "pitch jumped at " + t);
            assertTrue(Math.abs(current.back() - previous.back()) < 0.03F, "kickback jumped at " + t);
            previous = current;
        }
    }

    @Test
    void flashFadesOutIndependentlyOfCylinderTravel() {
        assertEquals(1.0F, RevolverRecoil.flash(0.0F), EPSILON);
        assertTrue(RevolverRecoil.flash(1.0F) > 0.0F && RevolverRecoil.flash(1.0F) < 1.0F);
        assertEquals(0.0F, RevolverRecoil.flash(1.9F), EPSILON);
    }

    @Test
    void cameraPunchIsSofterThanTheGunAndAlsoStartsAtRest() {
        assertEquals(RevolverRecoil.Camera.REST, RevolverRecoil.camera(-1.0F, 1.0F));
        assertEquals(RevolverRecoil.Camera.REST, RevolverRecoil.camera(RevolverRecoil.SETTLE_TICKS, 1.0F));
        assertFalse(RevolverRecoil.camera(0.0F, 1.0F).moving());
        float peak = 0.0F;
        float fovPeak = 0.0F;
        for (float t = 0.0F; t < 6.0F; t += 0.01F) {
            var cam = RevolverRecoil.camera(t, 1.0F);
            peak = Math.max(peak, cam.pitch());
            fovPeak = Math.max(fovPeak, cam.fov());
        }
        assertTrue(peak > 1.5F && peak < 3.0F, "the view punch must stay controlled next to the muzzle climb");
        assertTrue(fovPeak > 1.5F && fovPeak < 4.0F, "the concussive FOV punch must be felt without distorting aim");
        assertTrue(RevolverRecoil.camera(0.4F, 1.0F).concussion() > 0.5F, "large-caliber blast must trigger screen concussion");
    }

    @Test
    void cartridgesDifferentiateHeavyBlastAndDryFireProducesCrispSnapWithoutFlash() {
        var standard = RevolverRecoil.sample(0.8F, 1.0F, Cartridge.STANDARD);
        var scatter = RevolverRecoil.sample(0.8F, 1.0F, Cartridge.SCATTER);
        var blank = RevolverRecoil.sample(0.8F, 1.0F, Cartridge.BLANK);
        assertTrue(scatter.back() > standard.back() && standard.back() > blank.back() * 2.5F);
        assertTrue(scatter.flash() > standard.flash() && standard.flash() > blank.flash());
        assertTrue(scatter.gapFlash() > standard.gapFlash() && standard.gapFlash() > blank.gapFlash());
        assertEquals(1.0F, RevolverRecoil.gapFlash(0.0F), EPSILON);
        assertEquals(0.0F, RevolverRecoil.gapFlash(1.45F), EPSILON);

        var dry = RevolverRecoil.dryFire(1.2F);
        assertTrue(dry.moving());
        assertTrue(dry.pitch() < 0.0F, "heavy hammer drop must nudge the muzzle slightly downward");
        assertEquals(0.0F, dry.flash(), EPSILON);
        assertEquals(0.0F, dry.gapFlash(), EPSILON);
        assertEquals(RevolverRecoil.State.REST, RevolverRecoil.dryFire(RevolverRecoil.DRY_TICKS));

        var left = RevolverRecoil.camera(0.8F, 1.0F, Cartridge.STANDARD);
        var right = RevolverRecoil.camera(1.5F, 1.0F, Cartridge.SCATTER);
        var combined = left.add(right);
        assertEquals(left.pitch() + right.pitch(), combined.pitch(), EPSILON);
        assertEquals(left.fov() + right.fov(), combined.fov(), EPSILON);
    }
}
