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

    private static final double WAVELENGTH = 18, SWAY = 1.22;
    private final ArrayDeque<Sample> trail = new ArrayDeque<>();
    private final Vec3 entryHead;
    private Vec3 centerline;
    private double distance,phase,amplitude;
    private float yaw;

    NagaCrawl(List<NagaCombat.PartPose> stance, float yaw) {
        this.yaw = yaw;
        entryHead = stance.get(0).center();
        centerline = entryHead;
        // Index the actual starting pose by joint, so straightening the coil can't snap a joint.
        for (int i = 0; i < stance.size(); i++)
            trail.addLast(new Sample(-i * NagaRig.LINK, stance.get(i).center()));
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
        for (int i = 1; i < previous.size(); i++) {
            double at = end - i * NagaRig.LINK;
            while (older.distance() > at && samples.hasNext()) {
                newer = older;
                older = samples.next();
            }
            double t = Mth.clamp((at - older.distance()) / (newer.distance() - older.distance()), 0, 1);
            Vec3 p = older.center().lerp(newer.center(), t);
            double ground = surface.height(p.x, p.z);
            if (!Double.isFinite(ground)) return null;
            double y = at < 0 ? p.y : ground + NagaDimensions.height(i) + .10;
            // Fade the initial neck elevation over the last link of the old trail.
            if (at < 0 && at > -NagaRig.LINK)
                y = Mth.lerp(1 + at / NagaRig.LINK, y, ground + NagaDimensions.height(i) + .10);
            points.add(new Vec3(p.x, Math.max(y, previous.get(i).center().y - .55), p.z));
        }
        Vec3 tangent=next.subtract(from).multiply(1,0,1).normalize().add(0,-.07,0);
        var head=previous.get(0);
        var desired=NagaRig.pose(next,tangent);
        float yaw=head.yaw()+Mth.clamp(Mth.wrapDegrees(desired.yaw()-head.yaw()),-14,14);
        float pitch=head.pitch()+Mth.clamp(desired.pitch()-head.pitch(),-11,11);
        var pose=NagaRig.fit(points,NagaRig.direction(new NagaCombat.PartPose(next,yaw,pitch)),surface);
        return pose.isEmpty()?null:new Step(next,center,end,nextPhase,nextAmplitude,heading,pose);
    }

    void commit(Step step) {
        distance = step.distance();
        centerline=step.centerline();phase=step.phase();amplitude=step.amplitude();
        yaw = step.yaw();
        trail.addFirst(new Sample(distance, step.head()));
        double keep = distance - 13 * NagaRig.LINK;
        while (trail.getLast().distance() < keep) trail.removeLast();
    }
}
