package dev.twilightwonderland.combat.naga;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** A distance-indexed trail. Each vertebra follows the head through a corner in order. */
final class NagaCrawl {
    private record Sample(double distance, Vec3 center) {}
    record Step(Vec3 head,Vec3 centerline,double distance,double phase,double amplitude,float yaw,
                List<NagaCombat.PartPose> poses) {}

    private static final double WAVELENGTH = 18, SWAY = 1.22, MAX_RELEASE_STEP = 1;
    private final ArrayDeque<Sample> trail = new ArrayDeque<>();
    private final double[] entrySpacing;
    private final Vec3 entryHead;
    private final boolean unfold;
    private Vec3 centerline;
    private double distance,phase,amplitude;
    private float yaw;

    NagaCrawl(List<NagaCombat.PartPose> stance, float yaw) {
        this(stance, yaw, true);
    }

    NagaCrawl(List<NagaCombat.PartPose> stance, float yaw, boolean unfold) {
        this.yaw = yaw;
        this.unfold = unfold;
        entryHead = stance.get(0).center();
        centerline = entryHead;
        entrySpacing = new double[stance.size()];
        trail.addLast(new Sample(0, entryHead));
        // In a tight corridor, draw the body through its occupied footprint instead of opening it sideways.
        for (int i = 1; i < stance.size(); i++) {
            entrySpacing[i] = entrySpacing[i - 1] + Math.max(.35, stance.get(i).center().distanceTo(stance.get(i - 1).center()));
            if (!unfold) trail.addLast(new Sample(-entrySpacing[i], stance.get(i).center()));
        }
    }

    float yaw() { return yaw; }
    Vec3 centerline() { return centerline; }

    Step probe(float heading,double stride,List<NagaCombat.PartPose> previous,NagaRig.Surface surface) {
        return probe(heading,stride,previous,surface,1);
    }

    Step probe(float heading,double stride,List<NagaCombat.PartPose> previous,NagaRig.Surface surface,double room) {
        Vec3 from = trail.getFirst().center();
        Vec3 center = centerline.add(NagaRig.forward(heading).scale(stride));
        double nextPhase=phase+stride;
        double swell=SWAY*NagaRig.smooth(nextPhase/6)*room;
        double nextAmplitude=amplitude+Mth.clamp(swell-amplitude,-.19,.12);
        double wave=nextAmplitude*Math.sin(nextPhase*2*Math.PI/WAVELENGTH);
        Vec3 next=center.add(NagaRig.forward(heading+90).scale(wave));
        double floor = surface.height(next.x, next.z);
        if (!Double.isFinite(floor)) return null;
        double end = distance + next.subtract(from).horizontalDistance();
        // Use the source stride for a small lift only. The lateral path travels through
        // every joint at the same wavelength, even when the speed changes.
        int entry = NagaSourceMotion.entry(NagaAction.ADVANCE);
        var motion = NagaSourceMotion.frame(NagaAction.ADVANCE,
                Mth.lerp(end / 9.5 % 1, entry, NagaSourceMotion.sourceEnd(NagaAction.ADVANCE)));
        var neutral = NagaSourceMotion.idle(0);
        double lift = .32 + .13 * Mth.clamp(motion.points().get(0).y - neutral.points().get(0).y, -1, 2);
        double height = floor + NagaDimensions.height(0) + lift;
        double entryFloor = surface.height(entryHead.x, entryHead.z);
        if (end < 3.0 && Double.isFinite(entryFloor)) {
            double entryHeight = floor + entryHead.y - entryFloor;
            height = Mth.lerp(NagaRig.smooth(end / 3.0), entryHeight, height);
        }
        next = new Vec3(next.x, Math.max(height, previous.get(0).center().y - .55), next.z);

        List<Vec3> points = new ArrayList<>(previous.size());
        points.add(next);
        var samples = trail.iterator();
        Sample newer = new Sample(end, next), older = samples.next();
        double spacingBlend = NagaRig.smooth(end / 18);
        boolean[] onTrail = new boolean[previous.size()];
        onTrail[0] = true;
        for (int i = 1; i < previous.size(); i++) {
            Vec3 old = previous.get(i).center();
            double at = end - Mth.lerp(spacingBlend, entrySpacing[i], i * NagaRig.LINK);
            Vec3 p = old;
            if (at >= 0 || !unfold) {
                while (older.distance() > at && samples.hasNext()) {
                    newer = older;
                    older = samples.next();
                }
                double span = newer.distance() - older.distance();
                double t = span > 1e-6 ? Mth.clamp((at - older.distance()) / span, 0, 1) : 0;
                Vec3 trace = older.center().lerp(newer.center(), t);
                if (!unfold) p = trace;
                else {
                    double join = NagaRig.smooth(at / (2.65 * NagaRig.LINK));
                    Vec3 pull = trace.subtract(old).multiply(1, 0, 1).scale(join);
                    onTrail[i] = onTrail[i - 1] && join == 1 && pull.lengthSqr() <= MAX_RELEASE_STEP * MAX_RELEASE_STEP;
                    p = old.add(limit(pull, MAX_RELEASE_STEP));
                }
            }
            double ground = surface.height(p.x, p.z);
            if (!Double.isFinite(ground)) return null;
            double y = ground + NagaDimensions.height(i) + .10;
            if (!unfold && at < 0) y = Mth.lerp(Mth.clamp(1 + at / NagaRig.LINK, 0, 1), p.y, y);
            points.add(new Vec3(p.x, Math.max(y, old.y - .55), p.z));
        }
        if (unfold && !onTrail[onTrail.length - 1]) {
            unload(points, onTrail, previous, spacingBlend, heading, NagaRig.smooth(end / 4) * (.45 + .55 * room));
            for (int i = 1; i < points.size(); i++) {
                Vec3 p = points.get(i);
                double ground = surface.height(p.x, p.z);
                if (!Double.isFinite(ground)) return null;
                points.set(i, new Vec3(p.x, Math.max(ground + NagaDimensions.height(i) + .10,
                        previous.get(i).center().y - .55), p.z));
            }
        }
        Vec3 tangent=next.subtract(from).multiply(1,0,1).normalize().add(0,-.07,0);
        var head=previous.get(0);
        var desired=NagaRig.pose(next,tangent);
        float yaw=head.yaw()+Mth.clamp(Mth.wrapDegrees(desired.yaw()-head.yaw()),-14,14);
        float pitch=head.pitch()+Mth.clamp(desired.pitch()-head.pitch(),-11,11);
        var pose=NagaRig.fit(points,NagaRig.direction(new NagaCombat.PartPose(next,yaw,pitch)),surface);
        return pose.isEmpty()?null:new Step(next,center,end,nextPhase,nextAmplitude,heading,pose);
    }

    // A parked coil is a pose, not a path the head took. Relax sharp turns and keep
    // the loose links spaced until they can join the actual travelled line.
    private void unload(List<Vec3> points, boolean[] onTrail, List<NagaCombat.PartPose> previous,
                        double spacingBlend, float heading, double release) {
        for (int pass = 0; pass < 6; pass++) {
            for (int i = 1; i < points.size(); i++) {
                if (onTrail[i]) continue;
                Vec3 front = points.get(i - 1), link = points.get(i).subtract(front).multiply(1, 0, 1);
                Vec3 along = i == 1 ? NagaRig.forward(heading).reverse() : front.subtract(points.get(i - 2)).multiply(1, 0, 1);
                float rear = NagaRig.pose(Vec3.ZERO, along).yaw();
                float bend = Mth.wrapDegrees(NagaRig.pose(Vec3.ZERO, link).yaw() - rear);
                double length = Mth.clamp(link.length(), 2.58, 3.14);
                Vec3 wish = NagaRig.forward(rear + Mth.clamp(bend, -62, 62)).scale(length);
                shift(points, previous, i, wish.subtract(link).scale(.7 * release));
            }
            for (int i = 0; i < points.size(); i++) for (int j = i + 3; j < points.size(); j++) {
                if (onTrail[i] && onTrail[j]) continue;
                Vec3 delta = points.get(j).subtract(points.get(i));
                double gap = 1.4 + 1.25 * NagaDimensions.taper(j), length = delta.length();
                if (length >= gap || delta.horizontalDistanceSqr() < 1e-6) continue;
                Vec3 apart = delta.multiply(1, 0, 1).normalize().scale((gap - length) * .42 * release);
                if (!onTrail[i]) shift(points, previous, i, apart.reverse());
                if (!onTrail[j]) shift(points, previous, j, apart);
            }
            for (int link = 1; link < points.size(); link++) {
                int j = pass % 2 == 0 ? link : points.size() - link, i = j - 1;
                if (onTrail[i] && onTrail[j]) continue;
                Vec3 delta = points.get(j).subtract(points.get(i));
                double length = delta.length();
                double rest = Mth.lerp(spacingBlend, entrySpacing[j] - entrySpacing[i], NagaRig.LINK);
                double tight = Math.max(.35, Math.min(2.82, rest) - .25), loose = Math.max(3.18, rest + .22);
                Vec3 change = delta.multiply(1, 0, 1).normalize().scale((length - Mth.clamp(length, tight, loose))
                        * (onTrail[i] || onTrail[j] ? 1 : .5));
                if (!onTrail[i]) shift(points, previous, i, change);
                if (!onTrail[j]) shift(points, previous, j, change.reverse());
            }
        }
    }

    private static void shift(List<Vec3> points, List<NagaCombat.PartPose> previous, int part, Vec3 change) {
        Vec3 p = points.get(part), old = previous.get(part).center();
        Vec3 travel = p.subtract(old).add(change).multiply(1, 0, 1);
        Vec3 next = old.add(limit(travel, MAX_RELEASE_STEP));
        points.set(part, new Vec3(next.x, p.y, next.z));
    }

    private static Vec3 limit(Vec3 delta, double maximum) {
        double length = delta.length();
        return length > maximum ? delta.scale(maximum / length) : delta;
    }

    /** Pull a pinned outer curve off the old trail without re-posing the rest of the snake. */
    static List<NagaCombat.PartPose> releaseRear(Step lead, List<NagaCombat.PartPose> previous,
                                                 NagaRig.Surface surface, int first, double side) {
        var points = new ArrayList<Vec3>(previous.size());
        for (int part = 0; part < first; part++) points.add(lead.poses().get(part).center());
        for (int part = first; part < previous.size(); part++) {
            Vec3 old = previous.get(part).center(), front = previous.get(part - 1).center();
            Vec3 along = front.subtract(old).multiply(1, 0, 1).normalize();
            double yield = Math.max(.4, 1 - (part - first) * .17);
            Vec3 move = along.scale(.14).add(new Vec3(-along.z, 0, along.x).scale(side * yield));
            Vec3 next = old.add(move);
            double floor = surface.height(next.x, next.z), base = surface.height(old.x, old.z);
            if (!Double.isFinite(floor) || !Double.isFinite(base)) return List.of();
            next = next.add(0, Mth.clamp(floor - base, -.37, .37), 0);
            double link = points.get(part - 1).distanceTo(next);
            if (link < Math.min(1.95, front.distanceTo(old) - .12) || link > Math.max(3.8, front.distanceTo(old) + .06))
                return List.of();
            points.add(next);
        }
        return NagaRig.fit(points, NagaRig.direction(lead.poses().get(0)), surface);
    }

    void commit(Step step) {
        distance = step.distance();
        centerline=step.centerline();phase=step.phase();amplitude=step.amplitude();
        yaw = step.yaw();
        trail.addFirst(new Sample(distance, step.head()));
        double keep = distance - Math.max(13 * NagaRig.LINK, entrySpacing[entrySpacing.length - 1] + NagaRig.LINK);
        while (trail.getLast().distance() < keep) trail.removeLast();
    }
}
