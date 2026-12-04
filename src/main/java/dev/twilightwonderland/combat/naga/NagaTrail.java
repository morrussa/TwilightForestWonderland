package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

/** Accepted ground travel only; rejected steps never enter the body's history. */
public final class NagaTrail {
    private final List<Vec3> points = new ArrayList<>();
    public void reset(Vec3 root, List<NagaCombat.PartPose> body, float yaw) {
        points.clear();
        points.add(root);
        for (var part : body) {
            Vec3 p = new Vec3(part.center().x, root.y, part.center().z);
            if (p.distanceToSqr(points.get(points.size() - 1)) > .01) points.add(p);
        }
        if (points.size() == 1) points.add(root.subtract(NagaRig.forward(yaw).scale(48)));
    }
    public void accept(Vec3 root) {
        if (points.isEmpty()) { points.add(root); return; }
        if (root.subtract(points.get(0)).horizontalDistanceSqr() < 1e-8) return;
        points.add(0, root);
        double length = 0;
        for (int i = 1; i < points.size(); i++) {
            length += points.get(i).distanceTo(points.get(i - 1));
            if (length > 60) { points.subList(i + 1, points.size()).clear(); break; }
        }
        if (points.size() > 1024) points.remove(points.size() - 1);
    }
    public Vec3 behind(Vec3 candidate, double distance, float yaw) {
        Vec3 previous = candidate;
        for (Vec3 point : points) {
            double length = point.subtract(previous).horizontalDistance();
            if (length > 1e-8 && distance <= length) return previous.lerp(point, distance / length);
            distance -= length;
            previous = point;
        }
        Vec3 direction = points.size() > 1
                ? points.get(points.size() - 1).subtract(points.get(points.size() - 2)).multiply(1, 0, 1).normalize()
                : NagaRig.forward(yaw).scale(-1);
        return previous.add(direction.scale(Math.max(0, distance)));
    }
}
