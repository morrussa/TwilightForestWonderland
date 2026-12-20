package dev.twilightwonderland.lake;

import dev.twilightwonderland.mixin.ArrowInGroundAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;

/** A short, contiguous movement history. Never store NBT, item stacks, AI, health or block states. */
final class WatchTrail {
    static final int TICKS = 100;
    static final double MAX_STEP_SQR = 4 * 4;
    private final Deque<Frame> frames = new ArrayDeque<>();
    private int lastTick;

    record Frame(Vec3 pos, Vec3 velocity, float yaw, float pitch, float head, float body,
                 boolean grounded, float fallDistance) {
        static Frame of(Entity entity) {
            return new Frame(entity.position(), entity.getDeltaMovement(), entity.getYRot(), entity.getXRot(),
                    entity.getYHeadRot(), entity instanceof LivingEntity living ? living.yBodyRot : entity.getYRot(),
                    entity.onGround(), entity.fallDistance);
        }

        void apply(Entity entity) {
            entity.setOldPosAndRot();
            entity.setPos(pos);
            entity.setYRot(yaw);
            entity.setXRot(pitch);
            entity.setYHeadRot(head);
            entity.setYBodyRot(body);
            entity.setOnGround(grounded);
            entity.fallDistance = fallDistance;
            if (entity instanceof AbstractArrow arrow) {
                // Only clear embed state after a real, unobstructed step away from the impact.
                ((ArrowInGroundAccessor) arrow).twilightWonderland$setInGround(false);
            }
            entity.setDeltaMovement(Vec3.ZERO);
            // Force the vanilla tracker to send this step even for 20-tick projectiles and drops.
            entity.hasImpulse = true;
        }
    }

    void record(int tick, Frame frame) {
        if (!frames.isEmpty()) {
            if (tick == lastTick) return; // Overlapping watches share one history.
            if (tick != lastTick + 1 || frames.getLast().pos.distanceToSqr(frame.pos) > MAX_STEP_SQR) {
                frames.clear();
            }
        }
        lastTick = tick;
        if (frames.size() > TICKS) frames.removeFirst();
        frames.addLast(frame);
    }

    boolean seen(int tick) {
        return lastTick == tick;
    }

    /** Skip the stationary ends, retaining pauses and turns in the middle, including out-and-back paths. */
    Deque<Frame> reverse(Vec3 now) {
        Deque<Frame> path = new ArrayDeque<>();
        if (frames.isEmpty() || frames.getLast().pos.distanceToSqr(now) > MAX_STEP_SQR) return path;
        var iterator = frames.descendingIterator();
        while (iterator.hasNext() && path.size() < TICKS) {
            Frame frame = iterator.next();
            if (!path.isEmpty() || frame.pos.distanceToSqr(now) > 1.0E-5) path.addLast(frame);
        }
        while (path.size() > 1) {
            Frame end = path.removeLast();
            if (path.getLast().pos.distanceToSqr(end.pos) > 1.0E-5) {
                path.addLast(end);
                break;
            }
        }
        if (path.stream().noneMatch(f -> f.pos.distanceToSqr(now) >= 0.01)) path.clear();
        return path;
    }
}
