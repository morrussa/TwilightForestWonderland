package dev.twilightwonderland.grapple;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Predicate;

/**
 * Pure, deterministic physics kernel for both Grappling Hook modes:
 * <ol>
 *   <li><b>Swing Mode</b> ({@link #stepSwing}): Apex Pathfinder / OW Wrecking Ball pendulum swing with
 *       tangential energy conservation, air-strafe arc carving, look-steering up to 85°, look-break past 112°,
 *       jump slingshot release, and straight-pull ledge mantle assist.</li>
 *   <li><b>Seat-Anchor Mode</b> ({@link #stepSeatTether}): Non-auto-retracting crimson silk tether with
 *       manual length clamping/reeling and high-speed no-look rapid pull-back.</li>
 * </ol>
 * Every method is stateless and side-effect-free so it can be unit-tested exhaustively without Minecraft runtime.
 */
public final class GrapplePhysics {

    public enum DetachReason {
        NONE,
        ARRIVED,
        LEDGE_MANTLED,
        JUMP_SLINGSHOT,
        LOOK_BREAK,
        TIMEOUT,
        OUT_OF_RANGE,
        OBSTRUCTED,
        RELEASED_BY_PLAYER
    }

    public record SwingInput(
            Vec3 playerPos,
            Vec3 velocity,
            Vec3 anchorPos,
            double ropeLength,
            Vec3 lookDir,
            double strafeInput,
            double forwardInput,
            boolean jumpPressed,
            boolean onGround,
            @Nullable Ledge ledge,
            int activeTicks,
            boolean hasBrooch
    ) {}

    public record SwingResult(
            Vec3 nextVelocity,
            double nextRopeLength,
            boolean detach,
            DetachReason reason,
            boolean mantling,
            boolean resetFallDistance,
            double tension
    ) {
        public boolean ledgeMantled() {
            return reason == DetachReason.LEDGE_MANTLED;
        }
    }

    /** World-space collision boxes, sampled again each tick. The rope attaches to the torso, not the feet. */
    public record Ledge(AABB body, AABB support, int ticks) {}
    private static final double RIM_CLEARANCE = 0.08D;
    private static final int MANTLE_LIMIT_TICKS = 24;

    public record TetherInput(
            Vec3 playerPos,
            Vec3 velocity,
            Vec3 anchorPos,
            double targetLength,
            double maxLength,
            boolean pullingBack,
            int pullBackTicks,
            int blockedTicks,
            boolean hasBrooch
    ) {}

    public record TetherResult(
            Vec3 nextVelocity,
            boolean detach,
            DetachReason reason,
            boolean resetFallDistance,
            boolean arrivedAtSeat,
            double tension
    ) {}

    /** Initial launch kick applied on the tick a Swing grapple latches onto a solid block. */
    public static Vec3 computeSwingLaunchImpulse(Vec3 playerPos, Vec3 currentVel, Vec3 anchorPos, boolean onGround) {
        Vec3 toAnchor = anchorPos.subtract(playerPos);
        double dist = toAnchor.length();
        if (dist < 1.0E-4D) return currentVel;
        Vec3 dir = toAnchor.scale(1.0D / dist);
        double lift = onGround ? GrappleConfig.SWING_INITIAL_LIFT : Math.max(0.08D, dir.y * 0.16D);
        Vec3 kick = dir.scale(GrappleConfig.SWING_INITIAL_PULL).add(0.0D, lift, 0.0D);
        return clampSpeed(currentVel.scale(0.65D).add(kick), GrappleConfig.SWING_MAX_SPEED);
    }

    /** Advances Swing Mode by one server tick (20 Hz). */
    public static SwingResult stepSwing(SwingInput in) {
        Vec3 toAnchor = in.anchorPos().subtract(in.playerPos());
        double dist = toAnchor.length();
        Vec3 ropeDir = toAnchor.normalize();
        Vec3 look = normalizeOrFallback(in.lookDir(), ropeDir);

        // 1. Timeout check
        if (in.activeTicks() >= GrappleConfig.SWING_MAX_DURATION_TICKS) {
            return new SwingResult(in.velocity(), in.ropeLength(), true, DetachReason.TIMEOUT, false, false, 0.0D);
        }

        // 2. Look-break check (looking sharply away from the anchor breaks the swing cleanly like Pathfinder)
        double lookDot = clamp(look.dot(ropeDir), -1.0D, 1.0D);
        double lookAngleDeg = Math.toDegrees(Math.acos(lookDot));
        boolean climbing = in.ledge() != null && in.ledge().ticks() > 0;
        // Once the feet clear the rim, the original hit point is below/behind the player.
        if (!climbing && in.activeTicks() >= GrappleConfig.SWING_GRACE_TICKS
                && lookAngleDeg >= GrappleConfig.LOOK_BREAK_ANGLE_DEG) {
            return new SwingResult(in.velocity(), in.ropeLength(), true, DetachReason.LOOK_BREAK, false, false, 0.0D);
        }

        // 3. Jump slingshot release (preserve & amplify tangential momentum + crisp vertical hop!)
        if (in.jumpPressed() && in.activeTicks() >= 2) {
            double broochBoost = in.hasBrooch() ? 1.06D : 1.0D;
            double horizMult = GrappleConfig.JUMP_SLINGSHOT_HORIZ_MULT * broochBoost;
            double nextY = Math.max(in.velocity().y + GrappleConfig.JUMP_SLINGSHOT_Y, GrappleConfig.JUMP_SLINGSHOT_Y);
            Vec3 launched = clampSpeed(new Vec3(in.velocity().x * horizMult, nextY, in.velocity().z * horizMult),
                    GrappleConfig.SWING_MAX_SPEED * 1.12D);
            boolean safeFall = launched.y > 0.15D;
            return new SwingResult(launched, in.ropeLength(), true, DetachReason.JUMP_SLINGSHOT, false, safeFall, 1.0D);
        }

        // 4. Stay attached throughout the climb. A straight shot must not steal a lateral swing.
        if (in.ledge() != null && Math.abs(in.strafeInput()) < 0.25D && in.forwardInput() >= -0.2D
                && (climbing || canStartMantle(in, toAnchor, look))) {
            return stepMantle(in, in.ledge(), dist);
        }

        // 5. Arrival check when very close to anchor
        if (dist < 1.0E-4D || (in.activeTicks() >= GrappleConfig.SWING_GRACE_TICKS && dist <= GrappleConfig.SWING_ARRIVAL_DIST)) {
            Vec3 finish = in.velocity().scale(0.85D);
            return new SwingResult(finish, dist, true, DetachReason.ARRIVED, false, finish.y > -0.25D, 0.3D);
        }

        // 6. Compute active carving intensity (A/D strafe + look offset up to 85°)
        double absStrafe = Math.min(1.0D, Math.abs(in.strafeInput()));
        double steerFrac = clamp((lookAngleDeg - 12.0D) / (GrappleConfig.STEER_MAX_ANGLE_DEG - 12.0D), 0.0D, 1.0D);
        double carveFactor = Math.max(absStrafe, steerFrac * 0.85D);

        // Gently reel rope shorter when pulling straight, hold slack longer while carving a wide arc
        double reelPerTick = lerp(0.38D, 0.11D, carveFactor);
        if (in.forwardInput() > 0.2D) reelPerTick += 0.10D;
        if (in.forwardInput() < -0.2D) reelPerTick *= 0.45D;
        double nextRopeLen = Math.max(GrappleConfig.SWING_ARRIVAL_DIST, Math.min(in.ropeLength(), dist + 0.35D) - reelPerTick);

        // 7. Apply inward winch pull + lateral air-strafe + look-steering tangential thrust
        Vec3 vel = in.velocity();
        double pullAccel = lerp(GrappleConfig.SWING_STRAIGHT_PULL, GrappleConfig.SWING_CARVE_PULL, carveFactor);
        vel = vel.add(ropeDir.scale(pullAccel));

        // Horizontal right vector relative to look direction (in MC: strafe > 0 is LEFT, strafe < 0 is RIGHT)
        Vec3 horizLook = new Vec3(look.x, 0.0D, look.z);
        if (horizLook.lengthSqr() > 1.0E-6D) {
            horizLook = horizLook.normalize();
            Vec3 leftDir = new Vec3(horizLook.z, 0.0D, -horizLook.x);
            if (Math.abs(in.strafeInput()) > 0.05D) {
                // Project strafe perpendicular to rope so it builds pure swing arc energy!
                Vec3 rawStrafe = leftDir.scale(in.strafeInput());
                Vec3 tangStrafe = rawStrafe.subtract(ropeDir.scale(rawStrafe.dot(ropeDir)));
                vel = vel.add(tangStrafe.scale(GrappleConfig.SWING_STRAFE_ACCEL));
            }
        }

        // Look-steering: gently nudges velocity toward the tangential component of where you're looking!
        if (steerFrac > 0.05D) {
            Vec3 lookTang = look.subtract(ropeDir.scale(look.dot(ropeDir)));
            double ltLen = lookTang.length();
            if (ltLen > 1.0E-4D) {
                vel = vel.add(lookTang.scale((GrappleConfig.SWING_LOOK_STEER_ACCEL * steerFrac) / ltLen));
            }
        }

        // 8. Pendulum constraint: if taut (dist >= nextRopeLen) and moving outward, redirect outward velocity into arc!
        double tension = 0.0D;
        double radialSpeed = vel.dot(ropeDir); // positive = moving toward anchor, negative = moving away
        if (dist >= nextRopeLen) {
            tension = clamp((dist - nextRopeLen) * 1.4D + Math.max(0.0D, -radialSpeed) * 1.2D, 0.25D, 1.0D);
            if (radialSpeed < 0.0D) {
                Vec3 tangential = vel.subtract(ropeDir.scale(radialSpeed));
                double tangLen = tangential.length();
                double redirectedSpeed = (-radialSpeed) * GrappleConfig.PENDULUM_ENERGY_CONSERVATION;
                if (tangLen > 1.0E-4D) {
                    tangential = tangential.scale((tangLen + redirectedSpeed) / tangLen);
                }
                // Gentle radial restoring force so player stays on the arc
                double stretch = Math.min(dist - nextRopeLen, 1.5D);
                vel = tangential.add(ropeDir.scale(stretch * 0.22D));
            } else {
                // Moving inward under tension
                tension = Math.max(tension, 0.35D);
            }
        }

        // Slight upward air-support when swinging beneath a high anchor (classic pendulum counter-gravity feel)
        if (ropeDir.y > 0.15D && tension > 0.2D) {
            vel = vel.add(0.0D, 0.045D * ropeDir.y * tension, 0.0D);
        }

        vel = clampSpeed(vel, GrappleConfig.SWING_MAX_SPEED);

        // Fair fall-damage rule: only clear fallDistance when load-bearing rope meaningfully arrests descent or lifts player
        double deltaY = vel.y - in.velocity().y;
        boolean loadBearingArrest = tension >= 0.22D
                && ((in.velocity().y < -0.15D && deltaY >= GrappleConfig.FALL_ARREST_DELTA_Y)
                || (vel.y >= 0.08D && ropeDir.y > 0.10D));

        return new SwingResult(vel, nextRopeLen, false, DetachReason.NONE, false, loadBearingArrest, tension);
    }

    private static boolean canStartMantle(SwingInput in, Vec3 toAnchor, Vec3 look) {
        if (in.activeTicks() < 3 || toAnchor.horizontalDistance() > GrappleConfig.LEDGE_HORIZ_RADIUS
                || toAnchor.y > GrappleConfig.LEDGE_BELOW_MAX
                || in.ledge().body().minY >= in.ledge().support().maxY) return false;
        Vec3 forward = new Vec3(toAnchor.x, 0, toAnchor.z).normalize();
        double sideways = forward.x * in.velocity().z - forward.z * in.velocity().x;
        return Math.abs(sideways) < 0.4D && forward.dot(look) >= 0.7D * look.horizontalDistance();
    }

    private static SwingResult stepMantle(SwingInput in, Ledge ledge, double distance) {
        AABB body = ledge.body(), support = ledge.support();
        Vec3 offset = support.getCenter().subtract(body.getCenter());
        double rise = support.maxY - body.minY;
        boolean above = Math.abs(offset.x) < support.getXsize() * 0.35D
                && Math.abs(offset.z) < support.getZsize() * 0.35D;
        if (above && in.onGround() && Math.abs(rise) < 1.0E-4D) {
            return new SwingResult(Vec3.ZERO, distance, true, DetachReason.LEDGE_MANTLED, false, true, 0.0D);
        }
        if (ledge.ticks() >= MANTLE_LIMIT_TICKS) {
            return new SwingResult(in.velocity(), distance, true, DetachReason.OBSTRUCTED, false, false, 0.0D);
        }

        // Approach the outside of the face while lifting, then cross it and settle on the actual top.
        // Only issue velocities: vanilla still resolves every movement and reports the landing.
        Vec3 across = new Vec3(offset.x, 0.0D, offset.z);
        if (rise > 0.0D) {
            double padX = (body.getXsize() + support.getXsize()) * 0.5D + RIM_CLEARANCE;
            double padZ = (body.getZsize() + support.getZsize()) * 0.5D + RIM_CLEARANCE;
            across = across.subtract(clamp(offset.x, -padX, padX), 0.0D, clamp(offset.z, -padZ, padZ));
        }
        Vec3 move = clampSpeed(across.scale(0.55D), GrappleConfig.LEDGE_MANTLE_FORWARD_VEL);
        double lift = clamp(rise + (above ? -0.12D : RIM_CLEARANCE), -0.25D, GrappleConfig.LEDGE_MANTLE_UP_VEL);
        return new SwingResult(move.add(0, lift, 0), Math.min(in.ropeLength(), distance),
                false, DetachReason.NONE, true, lift >= 0.08D, 0.9D);
    }

    /** Pick the highest collision surface, not the top of an assumed full cube (slabs, stairs, etc.). */
    @Nullable
    static AABB ledgeSupport(List<AABB> boxes, AABB body, Predicate<AABB> clear) {
        AABB top = null;
        for (AABB box : boxes) {
            if (top == null || box.maxY > top.maxY || (box.maxY == top.maxY
                    && box.getXsize() * box.getZsize() > top.getXsize() * top.getZsize())) {
                top = box;
            }
        }
        if (top == null) return null;
        Vec3 offset = top.getCenter().subtract(body.getCenter());
        double rise = top.maxY - body.minY;
        AABB standing = body.move(offset.x, rise, offset.z).expandTowards(0, RIM_CLEARANCE, 0);
        if (!clear.test(standing)) return null;
        // Only sweep locally, not an entire 28-block HUD ray. Include both headroom and the lip.
        if (offset.horizontalDistance() <= GrappleConfig.LEDGE_HORIZ_RADIUS + 1.0D
                && (!clear.test(body.expandTowards(0, Math.max(0, rise + RIM_CLEARANCE), 0))
                || !clear.test(standing.expandTowards(-offset.x, 0, -offset.z)))) return null;
        return top;
    }

    /** Advances Seat-Anchor Mode (留座模式) by one server tick (20 Hz). */
    public static TetherResult stepSeatTether(TetherInput in) {
        Vec3 toAnchor = in.anchorPos().subtract(in.playerPos());
        double dist = toAnchor.length();
        double maxLen = Double.isFinite(in.maxLength())
                ? Math.max(GrappleConfig.MIN_TETHER_LENGTH, in.maxLength())
                : GrappleConfig.MIN_TETHER_LENGTH;
        double requestedLength = Double.isFinite(in.targetLength())
                ? in.targetLength()
                : GrappleConfig.MIN_TETHER_LENGTH;
        double targetLen = clamp(requestedLength, GrappleConfig.MIN_TETHER_LENGTH, maxLen);

        // 1. Active Rapid Pull-Back (player explicitly triggered pull-back without turning camera!)
        if (in.pullingBack()) {
            if (dist <= GrappleConfig.PULLBACK_ARRIVAL_DIST) {
                Vec3 landed = new Vec3(in.velocity().x * 0.25D, Math.max(0.08D, in.velocity().y * 0.25D), in.velocity().z * 0.25D);
                return new TetherResult(landed, true, DetachReason.ARRIVED, true, true, 0.4D);
            }
            if (in.blockedTicks() >= GrappleConfig.PULLBACK_BLOCKED_LIMIT_TICKS) {
                return new TetherResult(in.velocity().scale(0.5D), true, DetachReason.OBSTRUCTED, false, false, 0.0D);
            }
            if (in.pullBackTicks() >= GrappleConfig.PULLBACK_MAX_TICKS) {
                return new TetherResult(in.velocity().scale(0.6D), true, DetachReason.TIMEOUT, false, false, 0.0D);
            }
            Vec3 dir = toAnchor.scale(1.0D / dist);
            double speed = Math.min(GrappleConfig.PULLBACK_SPEED, Math.max(0.45D, dist * 0.48D));
            if (in.hasBrooch()) speed *= 1.08D;
            double lift = dir.y < 0.15D && dist > 2.5D ? GrappleConfig.PULLBACK_UP_LIFT : 0.04D;
            Vec3 pullVel = new Vec3(dir.x * speed, dir.y * speed + lift, dir.z * speed);
            boolean arrested = pullVel.y > -0.10D || (pullVel.y - in.velocity().y >= GrappleConfig.FALL_ARREST_DELTA_Y);
            return new TetherResult(pullVel, false, DetachReason.NONE, arrested, false, 1.0D);
        }

        // 2. Passive Tether (does NOT auto-retract! Snaps cleanly if forced beyond maxLength + snap margin)
        if (dist > maxLen + GrappleConfig.TETHER_SNAP_MARGIN) {
            return new TetherResult(in.velocity(), true, DetachReason.OUT_OF_RANGE, false, false, 0.0D);
        }

        // Inside target length: completely slack — zero forced movement!
        if (dist <= targetLen || dist < 1.0E-4D) {
            return new TetherResult(in.velocity(), false, DetachReason.NONE, false, false, 0.0D);
        }

        // Beyond target length (either hit tether rim or player manually shortened tether via Scroll):
        // smoothly constrain outward drift and gently reel back to targetLen without yanking player wildly.
        Vec3 ropeDir = toAnchor.scale(1.0D / dist);
        double excess = dist - targetLen;
        double tension = clamp(excess / 2.2D, 0.2D, 1.0D);

        Vec3 vel = in.velocity();
        double radial = vel.dot(ropeDir);
        if (radial < 0.0D) {
            // Cancel outward radial velocity component while keeping lateral combat strafing smooth!
            vel = vel.subtract(ropeDir.scale(radial));
        }
        double reelBoost = Math.min(excess * GrappleConfig.TETHER_REEL_STRENGTH, GrappleConfig.TETHER_MAX_REEL_SPEED);
        vel = vel.add(ropeDir.scale(reelBoost));

        // Only reset fall distance when the tether actually hangs above the player and arrests a fall!
        double deltaY = vel.y - in.velocity().y;
        boolean loadBearingArrest = ropeDir.y > 0.25D
                && in.velocity().y < -0.15D
                && deltaY >= GrappleConfig.FALL_ARREST_DELTA_Y;

        return new TetherResult(vel, false, DetachReason.NONE, loadBearingArrest, false, tension);
    }

    /** Clamps a manually adjusted Seat-Anchor tether length within [MIN_TETHER_LENGTH, maxLength]. */
    public static double adjustTetherLength(double currentLength, double delta, double maxLength) {
        double safeMax = Double.isFinite(maxLength)
                ? Math.max(GrappleConfig.MIN_TETHER_LENGTH, maxLength)
                : GrappleConfig.MIN_TETHER_LENGTH;
        double safeCurrent = Double.isFinite(currentLength)
                ? currentLength
                : GrappleConfig.MIN_TETHER_LENGTH;
        double safeDelta = Double.isFinite(delta) ? delta : 0.0D;
        return clamp(safeCurrent + safeDelta, GrappleConfig.MIN_TETHER_LENGTH, safeMax);
    }

    /**
     * Dynamic cooldown for Swing Mode: scales smoothly from 1.2s (short hops) to 4.5s (long swings),
     * reduced by 15% when Mad Hatter's Lv.1 Seat-Pin Tuning perk is active.
     */
    public static int computeSwingCooldownTicks(double distanceTraveled, int activeTicks, boolean hatterLv1Perk) {
        double distFactor = clamp(distanceTraveled / 26.0D, 0.0D, 1.0D);
        double timeFactor = clamp(activeTicks / 45.0D, 0.0D, 1.0D);
        double factor = clamp(distFactor * 0.65D + timeFactor * 0.35D, 0.0D, 1.0D);
        double ticks = lerp(GrappleConfig.SWING_MIN_COOLDOWN_TICKS, GrappleConfig.SWING_MAX_COOLDOWN_TICKS, factor);
        if (hatterLv1Perk) {
            ticks *= GrappleConfig.HATTER_PERK_COOLDOWN_MULT;
        }
        return Math.max(16, (int) Math.round(ticks));
    }

    public static int computePullBackCooldownTicks(boolean hatterLv1Perk) {
        double ticks = GrappleConfig.SEAT_PULLBACK_COOLDOWN_TICKS;
        if (hatterLv1Perk) ticks *= GrappleConfig.HATTER_PERK_COOLDOWN_MULT;
        return Math.max(20, (int) Math.round(ticks));
    }

    private static Vec3 clampSpeed(Vec3 v, double max) {
        double lenSq = v.lengthSqr();
        if (lenSq > max * max) {
            return v.scale(max / Math.sqrt(lenSq));
        }
        return v;
    }

    private static Vec3 normalizeOrFallback(Vec3 v, Vec3 fallback) {
        double lenSq = v.lengthSqr();
        return lenSq > 1.0E-6D ? v.scale(1.0D / Math.sqrt(lenSq)) : fallback;
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * clamp(t, 0.0D, 1.0D);
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    private GrapplePhysics() {}
}
