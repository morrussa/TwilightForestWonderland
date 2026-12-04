package dev.twilightwonderland.combat.collision;

import org.joml.Vector3d;

/**
 * Continuous translation and bounded rotational collision queries.
 * A rotational HIT is backed by an actual intersecting pose; conservative boxes never cause damage.
 * Tangencies or a spent query budget return UNRESOLVED, never a fabricated hit or guaranteed miss.
 */
public final class BoxSweep {
    public enum Status { HIT, MISS, UNRESOLVED }

    public record Result(Status status, double fraction, int evaluations) {
        public boolean isConfirmedHit() {
            return status == Status.HIT;
        }
    }

    public record Budget(int maxEvaluations, int maxDepth) {
        public Budget {
            if (maxEvaluations < 3 || maxEvaluations > 65536 || maxDepth < 1 || maxDepth > 24) {
                throw new IllegalArgumentException("Invalid sweep budget");
            }
        }
    }

    public static final Budget DEFAULT_BUDGET = new Budget(1024, 16);

    private BoxSweep() {}

    public static Result trace(BoxMotion attack, BoxMotion target) {
        return trace(attack, target, DEFAULT_BUDGET);
    }

    public static Result trace(BoxMotion attack, BoxMotion target, Budget budget) {
        if (attack.isTranslationOnly() && target.isTranslationOnly()) {
            return translation(attack, target);
        }
        Query query = new Query();
        Status status = rotation(attack, target, 0, 1, 0, budget, query);
        // The rotational search stores a witnessed time, not an earliest time of impact.
        return new Result(status, status == Status.HIT ? query.hitTime : Double.NaN, query.evaluations);
    }

    private static final class Query {
        int evaluations;
        double hitTime = Double.NaN;
    }

    private static Status rotation(BoxMotion attack, BoxMotion target, double start, double end,
                                   int depth, Budget budget, Query query) {
        if (query.evaluations + 3 > budget.maxEvaluations()) return Status.UNRESOLVED;
        double middle = (start + end) * 0.5;
        OrientedBox a = attack.at(middle), b = target.at(middle);
        query.evaluations++;
        if (a.intersects(b)) {
            query.hitTime = middle;
            return Status.HIT;
        }
        query.evaluations++;
        if (attack.at(start).intersects(target.at(start))) {
            query.hitTime = start;
            return Status.HIT;
        }
        query.evaluations++;
        if (attack.at(end).intersects(target.at(end))) {
            query.hitTime = end;
            return Status.HIT;
        }
        if (!a.inflated(attack.midpointMotionBound(end - start))
                .intersects(b.inflated(target.midpointMotionBound(end - start)))) {
            return Status.MISS;
        }
        if (depth >= budget.maxDepth()) return Status.UNRESOLVED;
        Status left = rotation(attack, target, start, middle, depth + 1, budget, query);
        if (left == Status.HIT) return left;
        Status right = rotation(attack, target, middle, end, depth + 1, budget, query);
        if (right == Status.HIT) return right;
        return left == Status.MISS && right == Status.MISS ? Status.MISS : Status.UNRESOLVED;
    }

    private static Result translation(BoxMotion attack, BoxMotion target) {
        OrientedBox a = attack.from(), b = target.from();
        Vector3d separation = b.center().sub(a.center());
        Vector3d velocity = target.displacement().sub(attack.displacement());
        double enter = 0, exit = 1;
        for (Vector3d axis : a.separatingAxes(b)) {
            double length = axis.length();
            if (length < 1.0e-10) continue;
            double radius = a.projectionRadius(axis) + b.projectionRadius(axis) + OrientedBox.EPSILON * length;
            double position = separation.dot(axis), speed = velocity.dot(axis);
            if (speed == 0) {
                if (Math.abs(position) > radius) return new Result(Status.MISS, Double.NaN, 1);
            } else {
                double first = (-radius - position) / speed;
                double last = (radius - position) / speed;
                enter = Math.max(enter, Math.min(first, last));
                exit = Math.min(exit, Math.max(first, last));
                if (enter > exit) return new Result(Status.MISS, Double.NaN, 1);
            }
        }
        return new Result(Status.HIT, enter, 1);
    }
}
