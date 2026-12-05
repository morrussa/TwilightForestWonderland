package dev.twilightwonderland.combat.naga;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import twilightforest.entity.boss.Naga;

import java.util.ArrayList;
import java.util.List;

/** Feed the live spine into the soil in order, rather than replacing a travelling S with a coil. */
final class NagaDive {
    private static final int WARNING = 10, DURATION = 58;
    private static final double RADIUS = 3.8, CORNER = Math.PI / 2 * RADIUS;
    private final List<NagaCombat.PartPose> start;
    private final double[] distance;
    private final Vec3 heading;
    private final double travel;

    private NagaDive(List<NagaCombat.PartPose> start, float yaw, double floor) {
        this.start = start;
        heading = NagaRig.forward(yaw);
        distance = new double[start.size()];
        for (int i = 1; i < distance.length; i++)
            distance[i] = distance[i - 1] + start.get(i).center().distanceTo(start.get(i - 1).center());
        travel = distance[distance.length - 1] + CORNER + Math.max(4, start.get(0).center().y - floor + 3);
    }

    static NagaDive plan(Naga naga, List<NagaCombat.PartPose> start, float yaw) {
        double floor = naga.getY();
        for (float turn : new float[]{0, -24, 24}) {
            var dive = new NagaDive(start, yaw + turn, floor);
            var previous = start;
            boolean safe = true;
            for (int age = 1; age <= DURATION; age++) {
                var next = dive.pose(age);
                if (!NagaTerrain.exitStep(naga, previous, next, floor)) { safe = false; break; }
                previous = next;
            }
            if (safe) return dive;
        }
        return null;
    }

    boolean complete(int age) { return age >= DURATION; }

    List<NagaCombat.PartPose> pose(int age) {
        if (age <= 0) return start;
        double travel = this.travel * NagaRig.smooth((age - WARNING) / (double) (DURATION - WARNING));
        var points = new ArrayList<Vec3>();
        for (double joint : distance) points.add(at(travel - joint));
        Vec3 nativeLook = travel<.05?heading:at(travel + .03).subtract(at(travel - .03)).normalize();
        Vec3 look = NagaRig.direction(start.get(0)).lerp(NagaRig.stableLook(nativeLook,heading),NagaRig.smooth(age/16.0)).normalize();
        return NagaRig.orient(points, look);
    }

    private Vec3 at(double s) {
        Vec3 head = start.get(0).center();
        if (s >= 0) {
            double angle = Math.min(s, CORNER) / RADIUS;
            return head.add(heading.scale(RADIUS * Math.sin(angle)))
                    .add(0, -RADIUS * (1 - Math.cos(angle)) - Math.max(0, s - CORNER), 0);
        }
        for (int i = 1; i < distance.length; i++)
            if (-s <= distance[i]) return start.get(i - 1).center().lerp(start.get(i).center(),
                    Mth.clamp((-s - distance[i - 1]) / Math.max(1e-6, distance[i] - distance[i - 1]), 0, 1));
        return start.get(start.size() - 1).center();
    }
}
