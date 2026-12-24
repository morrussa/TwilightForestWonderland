package dev.twilightwonderland.grapple;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.junit.jupiter.api.Test;

import java.util.List;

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
                pos, vel, anchor, 10.5D, look, 0.8D, 0.0D, false, false, null, 8, false));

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
                pos, vel, anchor, 22.0D, new Vec3(0, -0.5, 1), 0.0D, 0.0D, false, false, null, 6, false));

        assertFalse(res.detach());
        assertFalse(res.resetFallDistance(), "Slack downward tether must NEVER cheese Lich/vanilla fall damage");
    }

    @Test
    void jumpSlingshotBoostsMomentumAndBroochAmplifiesIt() {
        Vec3 anchor = new Vec3(0, 10, 10);
        Vec3 pos = new Vec3(0, 5, 4);
        Vec3 vel = new Vec3(0.70, 0.10, 0.40);

        var base = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                pos, vel, anchor, 8.0D, new Vec3(1, 0, 0), 1.0D, 0.0D, true, false, null, 10, false));
        var brooch = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                pos, vel, anchor, 8.0D, new Vec3(1, 0, 0), 1.0D, 0.0D, true, false, null, 10, true));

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
                pos, Vec3.ZERO, anchor, 10.0D, new Vec3(0, 0, -1), 0.0D, 0.0D, false, false, null, 2, false));
        assertFalse(early.detach(), "Grace ticks prevent accidental instant cancel");

        var afterGrace = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                pos, Vec3.ZERO, anchor, 10.0D, new Vec3(0, 0, -1), 0.0D, 0.0D, false, false, null,
                GrappleConfig.SWING_GRACE_TICKS, false));
        assertTrue(afterGrace.detach());
        assertEquals(GrapplePhysics.DetachReason.LOOK_BREAK, afterGrace.reason());
    }

    @Test
    void mantleKeepsRopeUntilLandingAndDoesNotHijackStrafeOrJump() {
        Vec3 anchor = new Vec3(0, 5.8, 2.0);
        Vec3 pos = new Vec3(0, 4.2, 0.0);
        AABB body = new AABB(-0.3, 3.21, -0.3, 0.3, 5.01, 0.3);
        AABB top = new AABB(-0.5, 5, 2, 0.5, 6, 3);
        var ledge = new GrapplePhysics.Ledge(body, top, 0);

        var mantled = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                pos, new Vec3(0, 0.1, 0.4), anchor, 3.0D, new Vec3(0, 0.3, 1),
                0.0D, 0.0D, false, false, ledge, 5, false));
        assertFalse(mantled.detach());
        assertFalse(mantled.ledgeMantled());
        assertTrue(mantled.mantling());
        assertTrue(mantled.nextVelocity().y >= GrappleConfig.LEDGE_MANTLE_UP_VEL);

        var carving = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                pos, new Vec3(0.4, 0.1, 0.3), anchor, 3.0D, new Vec3(0.7, 0.2, 0.7),
                1.0D, 0.0D, false, false, ledge, 5, false));
        assertFalse(carving.mantling());
        assertFalse(carving.detach());
        assertTrue(carving.nextVelocity().x > 0.4);
        var jump = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                pos, mantled.nextVelocity(), anchor, 3, new Vec3(0, 0, 1),
                0, 0, true, false, new GrapplePhysics.Ledge(body, top, 1), 6, false));
        assertEquals(GrapplePhysics.DetachReason.JUMP_SLINGSHOT, jump.reason());
        assertTrue(jump.nextVelocity().z > mantled.nextVelocity().z);
    }

    @Test
    void elevenBlockStraightShotClimbsSixBlocksAndLandsBeforeRelease() {
        // Reproduce the control course: eye at 1.62, wall starts at z=13, pitch -18 degrees.
        double pitch = Math.toRadians(18);
        Vec3 look = new Vec3(0, Math.sin(pitch), Math.cos(pitch));
        Vec3 anchor = new Vec3(2.5, 1.62 + 11 * Math.tan(pitch), 13 - 0.06);
        AABB top = new AABB(2, 5, 13, 3, 6, 14);
        AABB wall = new AABB(-4, 0, 13, 5, 6, 17);
        var collisions = List.of(Shapes.create(wall), Shapes.box(-4, -1, 0, 5, 0, 17));
        AABB body = new AABB(2.2, 0, 1.7, 2.8, 1.8, 2.3);
        Vec3 center = new Vec3(2.5, 0.99, 2);
        Vec3 velocity = GrapplePhysics.computeSwingLaunchImpulse(center, new Vec3(0, -0.0784, 0), anchor, true);
        double rope = center.distanceTo(anchor);
        int mantleTicks = 0;
        for (int tick = 1; tick <= 27; tick++) {
            // Vanilla clips vertical movement first, then horizontal, and applies air drag/gravity.
            double dy = Shapes.collide(Direction.Axis.Y, body, collisions, velocity.y);
            boolean grounded = dy != velocity.y && velocity.y < 0;
            body = body.move(0, dy, 0);
            double dz = Shapes.collide(Direction.Axis.Z, body, collisions, velocity.z);
            body = body.move(0, 0, dz);
            assertFalse(body.intersects(wall));
            center = new Vec3(2.5, body.minY + 0.99, body.getCenter().z);
            velocity = new Vec3(0, ((grounded ? 0 : velocity.y) - 0.08) * 0.98,
                    dz == velocity.z ? velocity.z * (tick == 1 ? 0.546 : 0.91) : 0);
            AABB support = GrapplePhysics.ledgeSupport(List.of(top), body, box -> !box.intersects(wall));
            assertNotNull(support);
            var step = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(center, velocity, anchor, rope, look,
                    0, 0, false, grounded, new GrapplePhysics.Ledge(body, support, mantleTicks), tick, false));
            if (step.detach()) {
                assertEquals(GrapplePhysics.DetachReason.LEDGE_MANTLED, step.reason());
                assertTrue(mantleTicks > 1 && grounded);
                assertEquals(6.0D, body.minY, 1.0E-6D);
                assertTrue(center.z > 13 && center.z < 14);
                return;
            }
            mantleTicks = step.mantling() ? mantleTicks + 1 : 0;
            rope = step.nextRopeLength();
            velocity = step.nextVelocity();
        }
        fail("Never stood on the ledge during the held press: " + body);
    }

    @Test
    void collisionSurfaceAndWholeHitboxDetermineMantleClearance() {
        AABB slab = new AABB(0, 5, 2, 1, 5.5, 3);
        AABB body = new AABB(0.2, 3, 0.1, 0.8, 4.8, 0.7);
        AABB ceiling = new AABB(0, 7.5, 2, 1, 8, 3);
        assertEquals(slab, GrapplePhysics.ledgeSupport(List.of(slab), body, b -> !b.intersects(ceiling)));
        assertNull(GrapplePhysics.ledgeSupport(List.of(), body, b -> true));
        assertNull(GrapplePhysics.ledgeSupport(List.of(slab), body.expandTowards(0, 0.5, 0),
                b -> !b.intersects(ceiling)), "Taller players cannot fit here");
        AABB step = new AABB(0, 5.5, 2.5, 1, 6, 3);
        assertEquals(step, GrapplePhysics.ledgeSupport(List.of(step, slab), body, b -> true));
        AABB lip = new AABB(0, 6.75, 1, 1, 7, 2);
        assertNull(GrapplePhysics.ledgeSupport(List.of(slab), body, b -> !b.intersects(lip)),
                "Empty destination is insufficient when the approach is obstructed");
    }

    @Test
    void nearTheHitPointOrHoveringAboveTheRimIsNotALanding() {
        AABB top = new AABB(2, 5, 13, 3, 6, 14);
        Vec3 hit = new Vec3(2.5, 5.2, 12.94);
        Vec3 look = new Vec3(0, 0.32, 1);
        for (double[] sample : List.of(new double[]{4.15, 12.7}, new double[]{6, 12.7}, new double[]{6.1, 13.5})) {
            double y = sample[0], z = sample[1];
            AABB body = new AABB(2.2, y, z - 0.3, 2.8, y + 1.8, z + 0.3);
            var result = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                    new Vec3(2.5, y + 0.99, z), Vec3.ZERO, hit, 2, look, 0, 0, false, true,
                    new GrapplePhysics.Ledge(body, top, 5), 16, true));
            assertFalse(result.detach());
            assertFalse(result.ledgeMantled());
        }
        AABB body = new AABB(2.2, 6, 13.2, 2.8, 7.8, 13.8);
        var airborne = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                new Vec3(2.5, 6.99, 13.5), Vec3.ZERO, hit, 2, look, 0, 0, false, false,
                new GrapplePhysics.Ledge(body, top, 6), 17, true));
        assertFalse(airborne.detach());
        var stuck = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                new Vec3(2.5, 6.99, 13.5), Vec3.ZERO, hit, 2, look, 0, 0, false, false,
                new GrapplePhysics.Ledge(body, top, 30), 43, true));
        assertEquals(GrapplePhysics.DetachReason.OBSTRUCTED, stuck.reason());
        assertFalse(stuck.resetFallDistance());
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
    void nonFiniteTetherLengthsCannotPoisonThePhysicsState() {
        assertEquals(8.0D, GrapplePhysics.adjustTetherLength(8.0D, Double.NaN, 24.0D), 1.0E-6D);
        assertEquals(GrappleConfig.MIN_TETHER_LENGTH + 1.0D,
                GrapplePhysics.adjustTetherLength(Double.NaN, 1.0D, 24.0D), 1.0E-6D);
        assertEquals(GrappleConfig.MIN_TETHER_LENGTH,
                GrapplePhysics.adjustTetherLength(8.0D, 2.0D, Double.NaN), 1.0E-6D);

        var result = GrapplePhysics.stepSeatTether(new GrapplePhysics.TetherInput(
                new Vec3(8, 0, 0), Vec3.ZERO, Vec3.ZERO,
                Double.NaN, Double.NaN, false, 0, 0, false));
        assertTrue(Double.isFinite(result.nextVelocity().x));
        assertTrue(Double.isFinite(result.nextVelocity().y));
        assertTrue(Double.isFinite(result.nextVelocity().z));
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
