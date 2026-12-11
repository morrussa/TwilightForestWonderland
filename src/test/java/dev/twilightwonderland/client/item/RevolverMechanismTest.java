package dev.twilightwonderland.client.item;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RevolverMechanismTest {
    private static final float EPSILON = 0.001F;
    private static final float INF = Float.POSITIVE_INFINITY;

    @Test
    void hammerStaysCockedWhenLoadedSlamsOnFireAndRecocksOnlyIfRoundsRemain() {
        var loadedIdle = RevolverMechanism.sample(true, 0.0F, INF, INF, 0.0F, 0.0F);
        var emptyIdle = RevolverMechanism.sample(false, 0.0F, INF, INF, 0.0F, 0.0F);
        assertEquals(RevolverMechanism.HAMMER_COCKED, loadedIdle.hammerDegrees(), EPSILON);
        assertEquals(0.0F, emptyIdle.hammerDegrees(), EPSILON);
        assertEquals(0.0F, loadedIdle.triggerDegrees(), EPSILON);

        var struck = RevolverMechanism.sample(true, 0.0F, 0.35F, INF, 0.0F, 0.0F);
        assertTrue(struck.hammerDegrees() < 0.0F, "hammer must bite onto the breech on ignition");
        assertEquals(RevolverMechanism.TRIGGER_PULLED, struck.triggerDegrees(), EPSILON);

        var recocked = RevolverMechanism.sample(true, 0.0F, 11.0F, INF, 0.0F, 0.0F);
        assertTrue(recocked.hammerDegrees() > 22.0F, "hammer must recock when rounds remain");
        assertEquals(0.0F, recocked.triggerDegrees(), EPSILON);

        var lastShotEmpty = RevolverMechanism.sample(false, 0.0F, 10.5F, INF, 0.0F, 0.0F);
        assertEquals(0.0F, lastShotEmpty.hammerDegrees(), EPSILON);
    }

    @Test
    void dryFireAndReloadAndInwardActuateHammerAndTriggerCleanly() {
        var dryPull = RevolverMechanism.sample(false, 0.0F, INF, 0.85F, 0.0F, 0.0F);
        var drySnap = RevolverMechanism.sample(false, 0.0F, INF, 1.35F, 0.0F, 0.0F);
        assertTrue(dryPull.hammerDegrees() > 18.0F && dryPull.triggerDegrees() < -15.0F);
        assertTrue(drySnap.hammerDegrees() < 0.0F);

        var open = RevolverMechanism.sample(true, 0.5F, INF, INF, 0.0F, 0.0F);
        assertEquals(0.0F, open.hammerDegrees(), EPSILON);

        var selfAim = RevolverMechanism.sample(true, 0.0F, INF, INF, 1.0F, 0.0F);
        assertTrue(selfAim.hammerDegrees() > RevolverMechanism.HAMMER_COCKED);
    }

    @Test
    void spentCasingsRideTheEjectorRodThenTumbleClearBeforeInsertion() {
        assertFalse(RevolverMechanism.spentCasing(false, 0.65F, 0.5F, 0).visible());
        assertFalse(RevolverMechanism.spentCasing(true, 0.10F, 0.0F, 0).visible());

        var seated = RevolverMechanism.spentCasing(true, 0.50F, 0.0F, 0);
        assertTrue(seated.visible());
        assertEquals(0.0F, seated.slideX(), EPSILON);
        assertEquals(0.0F, seated.viewDropY(), EPSILON);

        var pushed = RevolverMechanism.spentCasing(true, 0.63F, 0.5F, 0);
        assertTrue(pushed.visible());
        assertTrue(pushed.slideX() < 0.0F && pushed.slideX() > -1.2F / 16.0F);
        assertEquals(0.0F, pushed.viewDropY(), EPSILON);

        var falling = RevolverMechanism.spentCasing(true, 0.78F, 0.0F, 1);
        assertTrue(falling.visible());
        assertTrue(falling.viewDropY() < -0.05F && falling.viewDriftX() < 0.0F && falling.tumbleDegrees() > 0.0F);

        assertFalse(RevolverMechanism.spentCasing(true, 0.92F, 0.0F, 0).visible());
    }
}
