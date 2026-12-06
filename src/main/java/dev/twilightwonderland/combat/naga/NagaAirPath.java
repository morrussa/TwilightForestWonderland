package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.function.BiPredicate;

/** A committed snake track; the spine follows the distance already travelled by the head. */
public final class NagaAirPath {
    static final double MIN_RISE = 5, MAX_RISE = 30, SLAM_RADIUS = 4.5, SLAM_HEIGHT = 2.5;
    private static final double RISE = .31, DROP = .40, TRAIL_STEP = 1.0 / 64;
    private record Steer(double from, double peak, double until, Vec3 offset) {}
    private final Vec3 start, end, forward, side, hook;
    private final double height, bend;
    private final int flightTicks;
    private final List<Steer> steering;
    private Trail trail;

    public NagaAirPath(Vec3 start, Vec3 end, double height, double bend, int flightTicks) {
        this(start, end, height, bend, flightTicks, Vec3.ZERO, List.of());
    }

    private NagaAirPath(Vec3 start, Vec3 end, double height, double bend, int flightTicks, Vec3 hook, List<Steer> steering) {
        this.start = start;
        this.end = end;
        this.height = height;
        this.bend = bend;
        this.flightTicks = flightTicks;
        this.hook = hook;
        this.steering = List.copyOf(steering);
        forward = end.subtract(start).multiply(1, 0, 1).normalize();
        side = new Vec3(forward.z, 0, -forward.x);
    }

    public Vec3 start() { return start; }
    public Vec3 end() { return end; }
    public double height() { return height; }
    public int flightTicks() { return flightTicks; }
    int bendSide() { return (int) Math.signum(bend); }
    Vec3 impactPoint() { return end.add(0, -1.15, 0); }

    public double rise() {
        double peak = start.y;
        for (int i = 1; i <= flightTicks; i++) peak = Math.max(peak, at(i / (double) flightTicks).y);
        return peak - start.y + 1.5;
    }

    private static double lift(double t) {
        // Rise steeply, drive sideways across the crest, then fold the neck towards the ground.
        return Math.sin(Math.PI * .5 * Math.min(1, Math.min(t / RISE, (1 - t) / DROP)));
    }

    record Quarry(Target motion, AABB box, Vec3 feet, Vec3 eyes, Vec3 guard, boolean carryable, Vec3 watchedSide) {
        Quarry(Target motion, AABB box, Vec3 feet, Vec3 eyes, Vec3 guard, boolean carryable) {
            this(motion, box, feet, eyes, guard, carryable, Vec3.ZERO);
        }
        Vec3 offset(double ticks) { return motion.predicted(ticks).subtract(motion.center()); }
        boolean blocks(Vec3 source, Vec3 predictedOffset) {
            return source.subtract(feet.add(predictedOffset)).multiply(1, 0, 1).dot(guard) > 0;
        }
        double exposure(Vec3 source, Vec3 predictedOffset) {
            return source.subtract(feet.add(predictedOffset)).multiply(1, 0, 1).normalize().dot(watchedSide);
        }
    }

    record Ambush(NagaAirPath path, int contact, int damage, double score) {}

    record Target(Vec3 center, Vec3 velocity, double horizontalHorizon) {
        Target(Vec3 center, Vec3 velocity) { this(center, velocity, 48); }

        Vec3 predicted(double ticks) {
            Vec3 horizontal = velocity.multiply(1, 0, 1);
            if (horizontal.lengthSqr() > .55 * .55) horizontal = horizontal.normalize().scale(.55);
            double horizon = Math.max(0, Math.min(ticks, 48));
            return center.add(horizontal.scale(Math.min(horizon, horizontalHorizon)))
                    .add(0, Math.max(-4, Math.min(4, velocity.y * horizon)), 0);
        }
    }

    public Vec3 at(double t) {
        if (t < 0 || t > 1) {
            boolean launching = t < 0;
            double u = launching ? -t : t - 1;
            double ease = .18 * -Math.expm1(-u / .18);
            double slope = height * Math.PI * .5 / (launching ? RISE : DROP);
            double depth = 46 * u + (slope - 46) * ease;
            return (launching ? start : end).add(end.subtract(start).multiply(launching ? -ease : ease, 0, launching ? -ease : ease))
                    .add(0, -depth, 0);
        }
        double envelope = Math.sin(Math.PI * t);
        Vec3 point = start.lerp(end, t).add(0, (end.y - start.y) * (NagaRig.smooth(t) - t) + height * lift(t), 0)
                .add(side.scale(bend * envelope * envelope * Math.sin(2 * Math.PI * (t - .11))))
                .add(hook.scale(envelope * envelope));
        for (var turn : steering) if (t > turn.from && t < turn.until) {
            double f = t < turn.peak ? (t - turn.from) / (turn.peak - turn.from) : (turn.until - t) / (turn.until - turn.peak);
            point = point.add(turn.offset.scale(NagaRig.smooth(f)));
        }
        return point;
    }

    NagaAirPath steer(double t, Target target, int interceptTick) {
        if (t < .07 || t > .27 || steering.size() >= 3 || t > (interceptTick - 3.0) / flightTicks) return this;
        double peak = Math.max(.25, Math.min(.55, (interceptTick + 3.0) / flightTicks));
        Vec3 predicted = target.predicted((peak - t) * flightTicks);
        Vec3 error = predicted.subtract(mouth(peak)).multiply(1, 0, 1);
        if (error.lengthSqr() < .45 * .45 || error.lengthSqr() > 7 * 7) return this;
        Vec3 correction = error.scale(Math.min(.62, .85 / error.length()));
        var adjusted = new ArrayList<>(steering);
        adjusted.add(new Steer(t, peak, .78, correction));
        return new NagaAirPath(start, end, height, bend, flightTicks, hook, adjusted);
    }

    public int impactAge() { return NagaAction.ERUPTION_WARNING + flightTicks; }

    double progress(int age) {
        int elapsed = age - NagaAction.ERUPTION_WARNING;
        if (elapsed <= flightTicks) return elapsed / (double) flightTicks;
        double recovery = NagaAction.AIR_HUNT.duration - impactAge();
        double fraction = (elapsed - flightTicks) / recovery;
        var trace = trail();
        double landing = trace.distance(1);
        double speed = at(1).distanceTo(at(1 - 1.0 / flightTicks));
        double travel = 42 * NagaRig.smooth(fraction) + speed * recovery * fraction * (1 - fraction) * (1 - fraction);
        return trace.parameter(landing + travel, 2.125);
    }

    public Vec3 tangent(double t) { return at(t + .002).subtract(at(t - .002)).normalize(); }

    private NagaCombat.PartPose head(double t) { return NagaRig.pose(at(t), NagaRig.stableLook(tangent(t), forward)); }

    public List<NagaCombat.PartPose> body(double t, int count) {
        var trace = trail();
        double distance = trace.distance(t);
        var head = head(t);
        List<Vec3> points = new ArrayList<>(count + 1);
        points.add(head.center());
        for (int i = 1; i <= count; i++) points.add(at(trace.parameter(distance - i * NagaRig.LINK, t)));
        return NagaRig.orient(points, head, forward);
    }

    private Trail trail() {
        if (trail == null) trail = new Trail();
        return trail;
    }

    /** Arc distance is monotone even where the worm doubles back in height. */
    private final class Trail {
        private static final double FIRST = -2.125;
        private final Vec3[] points = new Vec3[273];
        private final double[] lengths = new double[points.length];

        Trail() {
            for (int i = 0; i < points.length; i++) {
                points[i] = at(time(i));
                if (i > 0) lengths[i] = lengths[i - 1] + points[i - 1].distanceTo(points[i]);
            }
        }

        private double time(int i) { return FIRST + i * TRAIL_STEP; }

        double distance(double t) {
            int i = Math.max(0, Math.min(points.length - 1, (int) Math.floor((t - FIRST) / TRAIL_STEP)));
            return lengths[i] + points[i].distanceTo(at(t));
        }

        double parameter(double distance, double before) {
            int index = Arrays.binarySearch(lengths, distance);
            if (index >= 0) return time(index);
            int hi = Math.max(1, Math.min(points.length - 1, -index - 1)), lo = hi - 1;
            double limit = Math.min(before, time(hi)), span = distance(limit) - lengths[lo];
            if (span < 1e-8) return time(lo);
            return time(lo) + (limit - time(lo)) * Math.max(0, Math.min(1, (distance - lengths[lo]) / span));
        }
    }

    static List<Ambush> ambushes(Vec3 boss, Quarry primary, List<Quarry> neighbors, NagaRig.Surface surface,
                                 BiPredicate<Vec3, Vec3> visible, boolean lowArc) {
        return ambushes(boss, primary, neighbors, surface, visible, lowArc, false);
    }

    static List<Ambush> ambushes(Vec3 boss, Quarry primary, List<Quarry> neighbors, NagaRig.Surface surface,
                                 BiPredicate<Vec3, Vec3> visible, boolean lowArc, boolean widerSearch) {
        Vec3 direction = primary.motion().center().subtract(boss).multiply(1, 0, 1).normalize();
        if (direction.lengthSqr() < .5) direction = new Vec3(0, 0, 1);
        var candidates = new ArrayList<Ambush>();
        int warning = NagaAction.ERUPTION_WARNING;
        boolean heavy = !primary.carryable();
        double[] approaches = lowArc ? new double[]{3.5, 6, 9} : widerSearch ? new double[]{5, 9, 14, 19} : new double[]{7, 11, 15};
        double[] reaches = lowArc ? heavy ? new double[]{1.7, 3.6, 5.5} : new double[]{5, 9, 13}
                : widerSearch ? new double[]{5, 10, 15, 20} : new double[]{8, 13, 18};
        float[] angles = !lowArc && widerSearch ? new float[]{0, -20, 20, -48, 48, -75, 75, -110, 110, -142, 142, 180}
                : new float[]{0, -40, 40, -85, 85, -135, 135, 180};
        double[] trims = widerSearch ? new double[]{0, 1.8, 3.2} : new double[]{0, 1.15, -1.15};
        for (float angle : angles)
            for (int ticks : lowArc ? heavy ? new int[]{34, 42} : new int[]{38, 50} : new int[]{44, 52})
                for (double approach : approaches)
                    for (double reach : reaches) {
                        Vec3 heading = NagaRig.rotate(direction, angle);
                        double crossing = approach / (approach + reach);
                        double intercept = lowArc ? Math.max(.12, crossing - .09) : crossing;
                        Vec3 predicted = primary.motion().predicted(warning + ticks * intercept);
                        Vec3 a = predicted.subtract(heading.scale(approach));
                        Vec3 b = heavy && lowArc ? primary.motion().predicted(warning + ticks).add(heading.scale(reach))
                                : predicted.add(heading.scale(reach));
                        if (a.subtract(boss).horizontalDistance() > 40 || b.subtract(boss).horizontalDistance() > 48
                                || b.subtract(a).horizontalDistanceSqr() < 16) continue;
                        double floor = surface.height(a.x, a.z), landing = surface.height(b.x, b.z);
                        if (!Double.isFinite(floor) || !Double.isFinite(landing)) continue;
                        Vec3 from = new Vec3(a.x, floor + 1.5, a.z), to = new Vec3(b.x, landing + 1.5, b.z);
                        if (lowArc) {
                            double h = Math.max(1.1, Math.abs(floor - landing) * .7);
                            if (h <= 3.5) rank(candidates, new NagaAirPath(from, to, h, angle < 0 ? -1.2 : 1.2, ticks),
                                    boss, primary, neighbors, visible, true);
                        } else {
                            if (primary.feet().y > floor + MAX_RISE || predicted.y < floor + 3.5) continue;
                            double ceiling = MAX_RISE - Math.max(0, landing - floor) - 1.5;
                            if (ceiling < MIN_RISE - 1.5) continue;
                            double baseline = from.y + (to.y - from.y) * NagaRig.smooth(crossing);
                            double desired = (predicted.y - baseline) / lift(crossing);
                            double twist = Math.min(3.9, (approach + reach) * .145);
                            for (double trim : trims) {
                                double h = Math.max(MIN_RISE - 1.5, Math.min(ceiling, desired + trim));
                                if (widerSearch) for (double bend : new double[]{-twist, 0, twist})
                                    rank(candidates, new NagaAirPath(from, to, h, bend, ticks), boss, primary, neighbors, visible, false);
                                else rank(candidates, new NagaAirPath(from, to, h, angle < 0 ? -twist : twist, ticks),
                                        boss, primary, neighbors, visible, false);
                            }
                        }
                    }
        candidates.sort(Comparator.comparingDouble(Ambush::score).reversed());
        return candidates;
    }

    static List<Ambush> perchRoutes(Vec3 boss, Quarry primary, NagaRig.Surface surface, BiPredicate<Vec3, Vec3> visible) {
        var candidates = new ArrayList<Ambush>();
        Vec3 origin = primary.motion().predicted(NagaAction.ERUPTION_WARNING + 26);
        Vec3 towards = origin.subtract(boss).multiply(1, 0, 1).normalize();
        if (towards.lengthSqr() < .5) towards = new Vec3(0, 0, 1);
        // Asymmetric routes let the launch and landing both use open ground instead of
        // forcing the spine towards the same obstruction on the far side of the perch.
        for (int angle = 0; angle < 360; angle += 24) for (int turn : new int[]{-120, -72, 72, 120, 180}) {
            Vec3 entry = NagaRig.rotate(towards, angle), exit = NagaRig.rotate(entry, turn);
            for (double distance : new double[]{10, 15, 20}) {
                Vec3 a = origin.add(entry.scale(distance)), b = origin.add(exit.scale(distance + 1));
                if (a.subtract(boss).horizontalDistance() > 38 || b.subtract(boss).horizontalDistance() > 41) continue;
                double floor = surface.height(a.x, a.z), landing = surface.height(b.x, b.z);
                if (!Double.isFinite(floor) || !Double.isFinite(landing) || primary.feet().y > floor + MAX_RISE) continue;
                Vec3 from = new Vec3(a.x, floor + 1.5, a.z), to = new Vec3(b.x, landing + 1.5, b.z);
                Vec3 forward = to.subtract(from).multiply(1, 0, 1).normalize();
                Vec3 hook = origin.subtract(from.lerp(to, .5)).multiply(1, 0, 1).subtract(forward.scale(1.45));
                double ceiling = MAX_RISE - Math.max(0, landing - floor) - 1.5;
                if (ceiling < MIN_RISE - 1.5 || hook.horizontalDistance() > 14) continue;
                for (double clearance : new double[]{1.1, 2.0, 3.0}) {
                    double height = Math.max(MIN_RISE - 1.5, Math.min(ceiling, origin.y - (from.y + to.y) * .5 + clearance));
                    var path = new NagaAirPath(from, to, height, turn < 0 ? -1.6 : 1.6, 52, hook, List.of());
                    rank(candidates, path, boss, primary, List.of(), visible, false);
                }
            }
        }
        candidates.sort(Comparator.comparingDouble(Ambush::score).reversed());
        return candidates;
    }

    private static void rank(List<Ambush> candidates, NagaAirPath path, Vec3 boss, Quarry primary, List<Quarry> neighbors,
                             BiPredicate<Vec3, Vec3> visible, boolean low) {
        var attempt = estimate(path, primary, visible);
        if (attempt.contact() < 0) return;
        double score = attempt.score() - .09 * path.start().subtract(boss).horizontalDistance() - .10 * path.height();
        if (!low) score -= Math.abs(path.height() + 1.5 - 10) * .1;
        for (var other : neighbors) score += estimate(path, other, visible).damage() * .07;
        candidates.add(new Ambush(path, attempt.contact(), attempt.damage(), score));
    }

    static Ambush estimate(NagaAirPath path, Quarry target, BiPredicate<Vec3, Vec3> visible) {
        int warning = NagaAction.ERUPTION_WARNING, flight = path.flightTicks(), contact = -1;
        double watched = 0;
        Vec3 from = path.mouth(-1.0 / flight);
        for (int tick = 0; tick < flight; tick++) {
            Vec3 to = path.mouth(tick / (double) flight);
            Vec3 offset = target.offset(warning + tick);
            var box = target.box().move(offset);
            if (sweptMouth(from, to, box) && visible.test(closest(from, to, box.getCenter()), target.eyes().add(offset))) {
                if (target.blocks(from, offset)) return new Ambush(path, -1, 0, 0);
                contact = tick;
                watched = target.exposure(from, offset);
                break;
            }
            from = to;
        }
        double approachCost = watched * 14;
        if (contact >= 0 && target.carryable()) {
            int hold = (flight - contact - 1) / NagaAirAttack.HOLD_INTERVAL;
            int damage = (int) (NagaAirAttack.CAPTURE_DAMAGE + hold * NagaAirAttack.HOLD_DAMAGE + NagaAction.AIR_HUNT.damage);
            return new Ambush(path, contact, damage, damage - contact * .20 - approachCost);
        }
        Vec3 offset = target.offset(warning + flight), feet = target.feet().add(offset);
        var box = target.box().move(offset);
        Vec3 at = path.impactPoint();
        boolean impact = (contact < 0 || flight - contact >= 10) && slamReaches(at, box, feet.y)
                && !target.blocks(at, offset) && visible.test(at, slamContact(at, box));
        int damage = (int) ((contact >= 0 ? NagaAirAttack.CAPTURE_DAMAGE : 0) + (impact ? NagaAction.AIR_HUNT.damage : 0));
        double score = damage - (contact < 0 ? 3 : contact * .18) - approachCost;
        if (impact) score -= 1.7 * at.subtract(feet).horizontalDistance() + 2.0 * Math.sqrt(slamGap(at, box));
        return new Ambush(path, contact, damage, score);
    }

    static double slamGap(Vec3 at, AABB box) {
        Vec3 nearest = slamContact(at, box);
        return at.subtract(nearest).horizontalDistanceSqr();
    }

    static boolean slamReaches(Vec3 at, AABB box, double feet) {
        return Math.abs(feet - at.y) <= SLAM_HEIGHT && slamGap(at, box) < SLAM_RADIUS * SLAM_RADIUS;
    }

    static Vec3 slamContact(Vec3 at, AABB box) {
        return new Vec3(Math.max(box.minX, Math.min(box.maxX, at.x)),
                Math.max(box.minY + .35, Math.min(box.maxY, at.y)), Math.max(box.minZ, Math.min(box.maxZ, at.z)));
    }

    Vec3 mouth(double t) { return NagaRoar.mouth(head(t)); }

    static Vec3 closest(Vec3 a, Vec3 b, Vec3 point) {
        Vec3 d = b.subtract(a);
        double t = d.lengthSqr() < 1e-8 ? 0 : Math.max(0, Math.min(1, point.subtract(a).dot(d) / d.lengthSqr()));
        return a.add(d.scale(t));
    }

    public static boolean sweptMouth(Vec3 from, Vec3 to, AABB victim) {
        var reach = victim.inflate(1.65);
        return reach.contains(from) || reach.clip(from, to).isPresent();
    }
}
