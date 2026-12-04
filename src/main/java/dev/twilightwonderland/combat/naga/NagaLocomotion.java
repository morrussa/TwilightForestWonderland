package dev.twilightwonderland.combat.naga;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Distance-driven ground motion. The trail is independent of attack animation time. */
public final class NagaLocomotion {
    private final List<Vec3> trail = new ArrayList<>();
    private List<NagaCombat.PartPose> resting = List.of();
    private Vec3 lastRoot;
    private double distance;
    private boolean active;

    public void reset(Vec3 root, List<NagaCombat.PartPose> body, boolean preserve) {
        trail.clear();
        trail.add(root);
        for (int i = 1; i < body.size(); i++) {
            Vec3 p = body.get(i).center();
            trail.add(new Vec3(p.x, root.y, p.z));
        }
        resting = List.copyOf(body);
        lastRoot = root;
        distance = 0;
        active = preserve && !body.isEmpty();
    }

    public List<NagaCombat.PartPose> desired(Vec3 root, List<NagaCombat.PartPose> authored,
                                             List<NagaCombat.PartPose> previous) {
        if (lastRoot == null || resting.size() != authored.size()
                || lastRoot.distanceToSqr(root) > 64) reset(root, previous.isEmpty() ? authored : previous, false);
        double step = root.subtract(lastRoot).horizontalDistance();
        if (step > .005) {
            active = true;
            distance += step;
            trail.add(0, root);
            trim();
            lastRoot = root;
        }
        if (!active) return authored;
        if (distance < .005) return resting;
        int count = authored.size() - 1;
        double weight = Mth.clamp(distance / 8, 0, 1);
        List<Vec3> centers = new ArrayList<>();
        centers.add(authored.get(0).center());
        double headHeight = centers.get(0).y - root.y;
        for (int part = 1; part <= count; part++) {
            double along = part * NagaPoseSolver.LINK_LENGTH;
            Vec3 center = sample(along);
            Vec3 tangent = sample(Math.max(0, along - .5)).subtract(sample(along + .5)).multiply(1, 0, 1).normalize();
            Vec3 side = new Vec3(-tangent.z, 0, tangent.x);
            double wave = .85 * weight * Math.sin(Math.PI * part / count) * Math.sin(distance / 3.5 - along / 5);
            double height = Math.max(2.6, headHeight - part * 1.8);
            center = center.add(side.scale(wave)).add(0, height, 0);
            centers.add(resting.get(part).center().lerp(center, weight));
        }
        List<NagaCombat.PartPose> result = new ArrayList<>();
        result.add(authored.get(0));
        for (int part = 1; part <= count; part++) {
            Vec3 direction = centers.get(part - 1).subtract(centers.get(part)).normalize();
            if (part < count) direction = direction.add(centers.get(part).subtract(centers.get(part + 1)).normalize()).normalize();
            result.add(NagaBurrow.oriented(centers.get(part), direction, 0));
        }
        return result;
    }

    private Vec3 sample(double along) {
        for (int i = 1; i < trail.size(); i++) {
            double span = trail.get(i - 1).distanceTo(trail.get(i));
            if (span >= along && span > 1e-8) return trail.get(i - 1).lerp(trail.get(i), along / span);
            along -= span;
        }
        Vec3 end = trail.get(trail.size() - 1);
        Vec3 direction = trail.size() < 2 ? new Vec3(0, 0, -1)
                : end.subtract(trail.get(trail.size() - 2)).normalize();
        return end.add(direction.scale(along));
    }

    private void trim() {
        double length = 0;
        for (int i = 1; i < trail.size(); i++) {
            length += trail.get(i - 1).distanceTo(trail.get(i));
            if (length > 64) { trail.subList(i + 1, trail.size()).clear(); break; }
        }
        // Very small motions cannot grow the history without a fixed bound.
        if (trail.size() > 512) {
            for (int i = trail.size() - 2; i > 0; i -= 2) trail.remove(i);
        }
    }
}
