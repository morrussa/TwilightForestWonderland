package dev.twilightwonderland.grapple;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exhaustive pure-math tests for both Grappling Hook modes:
 * Swing Mode (Apex Pathfinder / OW Wrecking Ball pendulum) and Seat-Anchor Mode (manual crimson tether).
 */
class GrapplePhysicsTest {

    @Test
    void swingLaunchGivesGroundLiftAndPullTowardAnchor() {
        Vec3 player = new Vec3(0, 0, 0);
        Vec3 anchor = new Vec3(0, 8, 12);
        Vec3 launch = GrapplePhysics.computeSwingLaunchImpulse(player, Vec3.ZERO, anchor, true);
        assertTrue(launch.z > 0.30D, "Expected forward pull toward anchor");
        assertTrue(launch.y > GrappleConfig.SWING_INITIAL_LIFT, "Expected lift clearing ground");
        assertTrue(launch.length() <= GrappleConfig.SWING_MAX_SPEED + 1.0E-6D);
    }

    @Test
    void pendulumRedirectsOutwardVelocityIntoTangentialArcAndPreservesEnergy() {
        // Player hanging below-left of anchor, falling outward diagonally
        Vec3 anchor = new Vec3(0, 12, 0);
        Vec3 pos = new Vec3(0, 2, -6); // dist ~11.66
        Vec3 vel = new Vec3(0.45, -0.55, -0.35);
        Vec3 look = new Vec3(1, 0, 0);

        var res = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                pos, vel, anchor, 10.5D, look, 0.8D, 0.0D, false, false, false, 8, false));

        assertFalse(res.detach());
        assertTrue(res.tension() >= 0.25D, "Taut pendulum must register tension");
        assertTrue(res.nextVelocity().x > vel.x, "Air-strafe + pendulum should build lateral tangential arc speed");
        assertTrue(res.nextVelocity().y > vel.y + GrappleConfig.FALL_ARREST_DELTA_Y,
                "Taut overhead rope should meaningfully arrest downward fall");
        assertTrue(res.resetFallDistance(), "Load-bearing fall arrest should safely clear fallDistance");
    }

    @Test
    void slackOrDownwardSwingDoesNotCheeseFallDamage() {
        // Anchor is below the falling player, rope is slack -> must NOT reset fallDistance!
        Vec3 anchor = new Vec3(0, 0, 10);
        Vec3 pos = new Vec3(0, 12, 0);
        Vec3 vel = new Vec3(0, -0.8, 0);

        var res = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                pos, vel, anchor, 22.0D, new Vec3(0, -0.5, 1), 0.0D, 0.0D, false, false, false, 6, false));

        assertFalse(res.detach());
        assertFalse(res.resetFallDistance(), "Slack downward tether must NEVER cheese Lich/vanilla fall damage");
    }

    @Test
    void jumpSlingshotBoostsMomentumAndBroochAmplifiesIt() {
        Vec3 anchor = new Vec3(0, 10, 10);
        Vec3 pos = new Vec3(0, 5, 4);
        Vec3 vel = new Vec3(0.70, 0.10, 0.40);

        var base = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                pos, vel, anchor, 8.0D, new Vec3(1, 0, 0), 1.0D, 0.0D, true, false, false, 10, false));
        var brooch = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                pos, vel, anchor, 8.0D, new Vec3(1, 0, 0), 1.0D, 0.0D, true, false, false, 10, true));

        assertTrue(base.detach());
        assertEquals(GrapplePhysics.DetachReason.JUMP_SLINGSHOT, base.reason());
        assertTrue(base.nextVelocity().y >= GrappleConfig.JUMP_SLINGSHOT_Y);
        assertTrue(base.nextVelocity().horizontalDistance() > vel.horizontalDistance());
        assertTrue(brooch.nextVelocity().horizontalDistance() > base.nextVelocity().horizontalDistance());
    }

    @Test
    void lookBreakTriggersPastThresholdAfterGracePeriod() {
        Vec3 anchor = new Vec3(0, 5, 10);
        Vec3 pos = new Vec3(0, 5, 0);
        // Looking directly away from anchor (180 degrees > 112 deg)
        var early = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                pos, Vec3.ZERO, anchor, 10.0D, new Vec3(0, 0, -1), 0.0D, 0.0D, false, false, false, 2, false));
        assertFalse(early.detach(), "Grace ticks prevent accidental instant cancel");

        var afterGrace = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                pos, Vec3.ZERO, anchor, 10.0D, new Vec3(0, 0, -1), 0.0D, 0.0D, false, false, false,
                GrappleConfig.SWING_GRACE_TICKS, false));
        assertTrue(afterGrace.detach());
        assertEquals(GrapplePhysics.DetachReason.LOOK_BREAK, afterGrace.reason());
    }

    @Test
    void straightPullLedgeMantleAssistsCleanVaultWithoutStrafe() {
        Vec3 anchor = new Vec3(0, 5.8, 2.0);
        Vec3 pos = new Vec3(0, 4.2, 0.0);

        // Straight pull with clear ledge -> vaults cleanly up and forward
        var mantled = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                pos, new Vec3(0, 0.1, 0.4), anchor, 3.0D, new Vec3(0, 0.3, 1),
                0.0D, 0.0D, false, false, true, 5, false));
        assertTrue(mantled.detach());
        assertTrue(mantled.ledgeMantled());
        assertEquals(GrapplePhysics.DetachReason.LEDGE_MANTLED, mantled.reason());
        assertTrue(mantled.nextVelocity().y >= GrappleConfig.LEDGE_MANTLE_UP_VEL);

        // Carving strongly sideways does NOT hijack swing into a ledge mantle
        var carving = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                pos, new Vec3(0.4, 0.1, 0.3), anchor, 3.0D, new Vec3(0.7, 0.2, 0.7),
                1.0D, 0.0D, false, false, true, 5, false));
        assertFalse(carving.ledgeMantled());
    }

    @Test
    void seatAnchorPassiveTetherNeverAutoRetractsInsideTargetLength() {
        Vec3 anchor = new Vec3(0, 4, 0);
        Vec3 pos = new Vec3(6, 4, 8); // distance 10 <= target 18
        Vec3 vel = new Vec3(0.25, 0.0, 0.10);

        var res = GrapplePhysics.stepSeatTether(new GrapplePhysics.TetherInput(
                pos, vel, anchor, 18.0D, 24.0D, false, 0, 0, false));

        assertFalse(res.detach());
        assertEquals(vel, res.nextVelocity(), "Slack seat tether must NEVER auto-pull or alter movement");
        assertEquals(0.0D, res.tension(), 1.0E-6D);
        assertFalse(res.resetFallDistance());
    }

    @Test
    void seatAnchorManualLengthClampAndSnapBeyondMaxLength() {
        double maxLen = GrappleConfig.BASE_TETHER_MAX_LENGTH;
        assertEquals(GrappleConfig.MIN_TETHER_LENGTH, GrapplePhysics.adjustTetherLength(3.0D, -5.0D, maxLen), 1.0E-6D);
        assertEquals(maxLen, GrapplePhysics.adjustTetherLength(maxLen - 1.0D, 5.0D, maxLen), 1.0E-6D);

        // Exceeding maxLength + snap margin snaps cleanly
        Vec3 anchor = new Vec3(0, 4, 0);
        Vec3 farPos = new Vec3(maxLen + GrappleConfig.TETHER_SNAP_MARGIN + 1.0D, 4, 0);
        var snapped = GrapplePhysics.stepSeatTether(new GrapplePhysics.TetherInput(
                farPos, new Vec3(0.4, 0, 0), anchor, maxLen, maxLen, false, 0, 0, false));
        assertTrue(snapped.detach());
        assertEquals(GrapplePhysics.DetachReason.OUT_OF_RANGE, snapped.reason());

        // Shortening tether below current distance gently reels player inward without snapping
        Vec3 pos = new Vec3(14, 4, 0);
        var reeled = GrapplePhysics.stepSeatTether(new GrapplePhysics.TetherInput(
                pos, new Vec3(0.3, 0, 0), anchor, 10.0D, maxLen, false, 0, 0, false));
        assertFalse(reeled.detach());
        assertTrue(reeled.nextVelocity().x < 0.0D, "Manual shorten should reel player back toward seat");
        assertTrue(reeled.tension() > 0.2D);
    }

    @Test
    void seatAnchorRapidPullBackWorksWithoutLookingAndAbortsOnObstruction() {
        Vec3 anchor = new Vec3(0, 5, 0);
        Vec3 pos = new Vec3(12, 5, 0);

        // Mid-pull zooms swiftly toward anchor
        var pulling = GrapplePhysics.stepSeatTether(new GrapplePhysics.TetherInput(
                pos, Vec3.ZERO, anchor, 18.0D, 24.0D, true, 4, 0, false));
        assertFalse(pulling.detach());
        assertTrue(pulling.nextVelocity().x < -1.0D, "Rapid pull-back must zip directly toward reserved seat");

        // Arrival at seat detaches gently and marks arrivedAtSeat
        var arrived = GrapplePhysics.stepSeatTether(new GrapplePhysics.TetherInput(
                new Vec3(1.0, 5, 0), new Vec3(-1.0, 0, 0), anchor, 18.0D, 24.0D, true, 12, 0, false));
        assertTrue(arrived.detach());
        assertTrue(arrived.arrivedAtSeat());
        assertEquals(GrapplePhysics.DetachReason.ARRIVED, arrived.reason());
        assertTrue(arrived.resetFallDistance());

        // Persistent wall obstruction cleanly aborts pullback
        var blocked = GrapplePhysics.stepSeatTether(new GrapplePhysics.TetherInput(
                pos, Vec3.ZERO, anchor, 18.0D, 24.0D, true, 15, GrappleConfig.PULLBACK_BLOCKED_LIMIT_TICKS, false));
        assertTrue(blocked.detach());
        assertFalse(blocked.arrivedAtSeat());
        assertEquals(GrapplePhysics.DetachReason.OBSTRUCTED, blocked.reason());
    }

    @Test
    void dynamicCooldownScalesWithDistanceAndAppliesHatterLv1Perk() {
        int shortCd = GrapplePhysics.computeSwingCooldownTicks(3.0D, 6, false);
        int longCd = GrapplePhysics.computeSwingCooldownTicks(30.0D, 50, false);
        int longCdPerk = GrapplePhysics.computeSwingCooldownTicks(30.0D, 50, true);

        assertTrue(shortCd >= GrappleConfig.SWING_MIN_COOLDOWN_TICKS);
        assertEquals(GrappleConfig.SWING_MAX_COOLDOWN_TICKS, longCd);
        assertTrue(shortCd < longCd);
        assertTrue(longCdPerk < longCd, "Mad Hatter Lv.1 perk must reduce cooldown by ~15%");
        assertTrue(GrapplePhysics.computePullBackCooldownTicks(true) < GrapplePhysics.computePullBackCooldownTicks(false));
    }
}
