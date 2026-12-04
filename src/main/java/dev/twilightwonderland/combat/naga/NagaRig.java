package dev.twilightwonderland.combat.naga;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

/**
 * Front joints rotate about a planted shoulder; rear joints follow accepted ground travel.
 * No imported world-space animation or upward collision projection participates in this rig.
 */
public final class NagaRig {
    public static final double LINK = 3;
    private static final double[] REST = {-20, 40, 65, 60, 25};
    private static final double[] WINDUP = {-45, 50, 80, 70, 30};
    private static final double[] STRIKE = {-12, -8, 0, 12, 22};
    @FunctionalInterface public interface Surface { double height(double x, double z); }
    private NagaRig() {}
    public static Vec3 forward(float yaw) {
        double r = Math.toRadians(yaw);
        return new Vec3(-Math.sin(r), 0, Math.cos(r));
    }
    public static int shoulder(int count) { return Math.min(5, Math.max(1, count - 1)); }
    public static double smooth(double t) { t = Mth.clamp(t, 0, 1); return t * t * (3 - 2 * t); }
    private static double blend(double a, double b, double t) { return a + (b - a) * smooth(t); }
    public static double restAngle(int link, int neck) {
        return neck == 5 ? REST[link] : link == neck - 1 ? 20 : link == 0 ? -10 : 20;
    }
    public static NagaCombat.PartPose pose(Vec3 p, Vec3 forward) {
        return new NagaCombat.PartPose(p, (float) Math.toDegrees(Math.atan2(-forward.x, forward.z)),
                (float) -Math.toDegrees(Math.atan2(forward.y, forward.horizontalDistance())));
    }
    public static List<NagaCombat.PartPose> ground(Vec3 root, float yaw, int count, NagaTrail trail, Surface surface) {
        int neck = shoulder(count);
        double rise = 0, run = 0;
        for (int i = 0; i < neck; i++) {
            rise += LINK * Math.sin(Math.toRadians(restAngle(i, neck)));
            run += LINK * Math.cos(Math.toRadians(restAngle(i, neck)));
        }
        Vec3 shoulder = trail.behind(root, run, yaw);
        double ground = surface.height(shoulder.x, shoulder.z);
        if (!Double.isFinite(ground)) return List.of();
        List<Vec3> centers = new ArrayList<>();
        centers.add(new Vec3(root.x, ground + NagaDimensions.height(neck) + rise, root.z));
        double distance = 0;
        for (int i = 1; i <= count; i++) {
            Vec3 previous = centers.get(i - 1);
            double dy, step;
            if (i <= neck) {
                dy = -LINK * Math.sin(Math.toRadians(restAngle(i - 1, neck)));
                step = LINK * Math.cos(Math.toRadians(restAngle(i - 1, neck)));
            } else {
                Vec3 projected = trail.behind(root, distance + LINK, yaw);
                double floor = surface.height(projected.x, projected.z);
                if (!Double.isFinite(floor)) return List.of();
                dy = floor + NagaDimensions.height(i) - previous.y;
                if (Math.abs(dy) > .7) return List.of();
                step = Math.sqrt(LINK * LINK - dy * dy);
            }
            distance += step;
            Vec3 target = trail.behind(root, distance, yaw);
            Vec3 direction = target.subtract(previous).multiply(1, 0, 1).normalize();
            if (direction.lengthSqr() < .5) direction = forward(yaw).scale(-1);
            centers.add(previous.add(direction.scale(step)).add(0, dy, 0));
        }
        return orient(centers, neck, forward(yaw).add(0, Math.tan(Math.toRadians(restAngle(0, neck))), 0));
    }
    /** The resting rear is an open coil; movement later unrolls this very same path. */
    public static List<NagaCombat.PartPose> spawn(Vec3 root, float yaw, int count, int side, Surface surface) {
        var straight = new NagaTrail(); straight.reset(root, List.of(), yaw);
        var initial = ground(root, yaw, count, straight, surface);
        if (initial.isEmpty() || count < 8 || side == 0) return initial;
        int neck = shoulder(count);
        List<Vec3> centers = new ArrayList<>(initial.stream().map(NagaCombat.PartPose::center).toList());
        for (int i = neck + 1; i <= count; i++) {
            Vec3 direction = forward(yaw + side * 28 * (i - neck)).scale(-1);
            Vec3 guess = centers.get(i - 1).add(direction.scale(LINK));
            double floor = surface.height(guess.x, guess.z);
            if (!Double.isFinite(floor)) return List.of();
            double dy = floor + NagaDimensions.height(i) - centers.get(i - 1).y;
            if (Math.abs(dy) > .7) return List.of();
            centers.set(i, centers.get(i - 1).add(direction.scale(Math.sqrt(LINK * LINK - dy * dy))).add(0, dy, 0));
        }
        return orient(centers, neck, initial.get(0).center().subtract(initial.get(1).center()));
    }
    /** An action closes exactly on its starting stance, including yaw and body curvature. */
    public static List<NagaCombat.PartPose> action(List<NagaCombat.PartPose> start, NagaAction action,
                                                  double age, float yaw, int side) {
        if (start.size() < 3 || action == NagaAction.IDLE || age <= 0) return start;
        int count = start.size() - 1, neck = shoulder(count);
        if (age >= action.duration) return translate(start, forward(yaw).scale(chargeDistance(action, age)));
        List<Vec3> centers = new ArrayList<>(start.stream().map(NagaCombat.PartPose::center).toList());
        if (action == NagaAction.TAIL || action == NagaAction.SCATTER) {
            int anchor = Math.min(count - 2, Math.max(neck, 6));
            double sweep = action == NagaAction.TAIL
                    ? age < 30 ? blend(0, -24, age / 30) : age < 46 ? blend(-24, 62, (age - 30) / 16)
                    : blend(62, 0, (age - 46) / (action.duration - 46))
                    : age < 28 ? blend(0, -18, age / 28) : blend(-18, 0, (age - 28) / 38);
            for (int i = anchor + 1; i <= count; i++) {
                Vec3 old = start.get(i).center().subtract(start.get(i - 1).center());
                double angle = Math.toRadians(side * sweep * (i - anchor) / (count - anchor));
                Vec3 direction = new Vec3(old.x * Math.cos(angle) + old.z * Math.sin(angle),
                        old.y, old.z * Math.cos(angle) - old.x * Math.sin(angle));
                centers.set(i, centers.get(i - 1).add(direction));
            }
        } else if (action == NagaAction.BITE || action == NagaAction.CLOSE_BITE || action == NagaAction.CHARGE || action == NagaAction.STAGGER) {
            double turn = action == NagaAction.STAGGER ? 0 : age < 24 ? smooth(age / 24)
                    : age < 36 ? 1 : 1 - smooth((age - 36) / (action.duration - 36));
            for (int i = neck - 1; i >= 0; i--) {
                Vec3 initial = start.get(i).center().subtract(start.get(i + 1).center());
                double original = Math.toDegrees(Math.atan2(initial.y, initial.horizontalDistance()));
                double windup = neck == 5 ? WINDUP[i] : original + (i == 0 ? 8 : 10);
                double strike = neck == 5 ? STRIKE[i] : neck == 1 ? 15 : i == 0 ? 0 : 20;
                double angle;
                if (action == NagaAction.STAGGER)
                    angle = blend(original, original * .65, Math.sin(Math.PI * age / action.duration));
                else if (age < 18) angle = blend(original, windup, age / 18);
                else if (age < 28) angle = blend(windup, strike, (age - 18) / 10);
                else if (age < 36) angle = strike;
                else angle = blend(strike, original, (age - 36) / (action.duration - 36));
                double initialYaw = Math.toDegrees(Math.atan2(-initial.x, initial.z));
                float heading = (float) (initialYaw + Mth.wrapDegrees(yaw - initialYaw) * turn);
                if (action == NagaAction.CLOSE_BITE && neck == 5) {
                    double close = age < 28 ? smooth((age - 18) / 10) : age < 36 ? 1
                            : 1 - smooth((age - 36) / (action.duration - 36));
                    heading += (float) ((i - 2) * 25 * side * close);
                }
                double r = Math.toRadians(angle);
                Vec3 direction = forward(heading).scale(Math.cos(r)).add(0, Math.sin(r), 0);
                centers.set(i, centers.get(i + 1).add(direction.scale(LINK)));
            }
        }
        Vec3 look = centers.get(0).subtract(centers.get(1));
        return translate(orient(centers, neck, look), forward(yaw).scale(chargeDistance(action, age)));
    }
    public static double chargeDistance(NagaAction action, double age) {
        return action == NagaAction.CHARGE ? 7 * smooth((age - 32) / 16) : 0;
    }
    public static List<NagaCombat.PartPose> translate(List<NagaCombat.PartPose> poses, Vec3 shift) {
        return poses.stream().map(p -> new NagaCombat.PartPose(p.center().add(shift), p.yaw(), p.pitch())).toList();
    }
    /** Losing the supporting tail causes a finite collapse onto a new, shorter planted chain. */
    public static List<NagaCombat.PartPose> settle(List<NagaCombat.PartPose> start, double progress, double floor) {
        int count = start.size() - 1, neck = shoulder(count);
        double t = smooth(progress);
        List<Vec3> centers = new ArrayList<>(start.stream().map(NagaCombat.PartPose::center).toList());
        Vec3 tail = centers.get(count);
        centers.set(count, new Vec3(tail.x, tail.y + (floor + NagaDimensions.height(count) - tail.y) * t, tail.z));
        for (int i = count - 1; i >= 0; i--) {
            Vec3 direction = start.get(i).center().subtract(start.get(i + 1).center());
            double original = Math.atan2(direction.y, direction.horizontalDistance());
            double desired = i < neck ? Math.toRadians(restAngle(i, neck)) : 0;
            double angle = original + (desired - original) * t;
            Vec3 horizontal = direction.multiply(1, 0, 1).normalize();
            centers.set(i, centers.get(i + 1).add(horizontal.scale(LINK * Math.cos(angle))).add(0, LINK * Math.sin(angle), 0));
        }
        return orient(centers, neck, centers.get(0).subtract(centers.get(1)));
    }
    private static List<NagaCombat.PartPose> orient(List<Vec3> points, int shoulder, Vec3 look) {
        List<NagaCombat.PartPose> result = new ArrayList<>();
        result.add(pose(points.get(0), look));
        for (int i = 1; i < points.size(); i++) {
            Vec3 direction = i == points.size() - 1 ? points.get(i - 1).subtract(points.get(i))
                    : points.get(i - 1).subtract(points.get(i + 1));
            if (i >= shoulder) direction = direction.multiply(1, 0, 1);
            result.add(pose(points.get(i), direction));
        }
        return List.copyOf(result);
    }
    public static double jaw(NagaAction action, double age) {
        if (action == NagaAction.BITE || action == NagaAction.CLOSE_BITE || action == NagaAction.CHARGE)
            return age < 24 ? 5 + 32 * smooth(age / 24) : age < 32 ? blend(37, 5, (age - 24) / 8) : 5;
        if (action == NagaAction.RESONATE) return 5 + 28 * Math.sin(Math.PI * Math.min(1, age / action.duration));
        return 5;
    }
}
