package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.combat.collision.OrientedBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Advisory reach from active animation frames; actual hits still use the live swept body. */
public final class NagaAttackReach {
    private record Key(NagaAction action, int count) {}
    private static final Map<Key, List<OrientedBox>> WINDOWS = new ConcurrentHashMap<>();

    private NagaAttackReach() {}

    public static double chargeStep(int count) {
        return (count <= 5 ? .62 : .47) * NagaDimensions.SCALE;
    }

    public static boolean canReach(NagaAction action, int count, Vec3 root, float yaw, AABB target) {
        if (action != NagaAction.BITE && action != NagaAction.TAIL && action != NagaAction.CHARGE)
            return false;
        if (action == NagaAction.TAIL && count < 6) return false;
        AABB local = target.move(root.scale(-1)).inflate(.35);
        Quaterniond rotation = new Quaterniond().rotationY(Math.toRadians(yaw));
        Vec3 center = local.getCenter();
        OrientedBox victim = new OrientedBox(rotation.transform(new Vector3d(center.x, center.y, center.z)),
                new Vector3d(local.getXsize(), local.getYsize(), local.getZsize()).mul(.5), rotation);
        for (OrientedBox box : WINDOWS.computeIfAbsent(new Key(action, count), NagaAttackReach::sample))
            if (box.intersects(victim)) return true;
        return false;
    }

    private static List<OrientedBox> sample(Key key) {
        List<OrientedBox> windows = new ArrayList<>();
        List<NagaCombat.PartPose> idle = NagaPoseSolver.solve(
                NagaMotions.worldPoses(NagaAction.IDLE, 0, key.count, Vec3.ZERO, 0), List.of());
        List<NagaCombat.PartPose> previous = idle;
        for (int tick = 0; tick < key.action.activeEnd; tick++) {
            double travel = key.action == NagaAction.CHARGE
                    ? Math.max(0, tick - key.action.activeStart + 1) * chargeStep(key.count) : 0;
            List<NagaCombat.PartPose> next = new ArrayList<>(NagaMotions.worldPoses(key.action,
                    tick / (double) key.action.duration, key.count, new Vec3(0, 0, travel), 0));
            if (tick < 10) {
                double t = tick / 10.0, blend = t * t * (3 - 2 * t);
                for (int part = 0; part < next.size(); part++)
                    next.set(part, idle.get(part).lerp(next.get(part), blend));
            }
            previous = NagaPoseSolver.solve(next, previous);
            if (!key.action.active(tick)) continue;
            int first = key.action == NagaAction.TAIL ? Math.max(1, key.count - 2) : 0;
            int last = key.action == NagaAction.TAIL ? key.count : 0;
            for (int part = first; part <= last; part++)
                windows.add(NagaDimensions.box(previous.get(part), part, true));
        }
        return List.copyOf(windows);
    }
}
