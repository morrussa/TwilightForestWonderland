package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.combat.collision.OrientedBox;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import org.joml.Vector3d;
import twilightforest.entity.boss.Naga;
import java.util.List;

/** Validate fitted whole-body motion against solid terrain and retained ground contacts. */
public final class NagaTerrain {
    private NagaTerrain() {}
    public static double floor(Naga naga, double x, double z, double expected) {
        if (!naga.level().hasChunkAt(BlockPos.containing(x, expected, z))) return Double.NaN;
        Vec3 from = new Vec3(x, expected + 1.25, z);
        var hit = naga.level().clip(new ClipContext(from, from.add(0, -3, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, naga));
        return hit.getType() == HitResult.Type.MISS ? Double.NaN : hit.getLocation().y;
    }
    public static boolean clear(Naga naga, List<NagaCombat.PartPose> poses, boolean support) {
        if (poses.size() < 3) return false;
        int contacts = 0;
        for (int i = 0; i < poses.size(); i++) {
            var p = poses.get(i);
            if (!naga.level().hasChunkAt(BlockPos.containing(p.center()))) return false;
            if (naga.isRestrictionPointValid(naga.level().dimension())) {
                var home = naga.getRestrictionPoint().pos();
                if (Math.abs(p.center().x - home.getX()) > 46 || Math.abs(p.center().z - home.getZ()) > 46) return false;
            }
            var box = NagaDimensions.box(p, i, false);
            var broad = NagaCombat.bounds(box).deflate(.025);
            for (var shape : naga.level().getBlockCollisions(naga, broad))
                for (AABB block : shape.toAabbs()) {
                    double inset = Math.min(.025, Math.min(block.getXsize(), Math.min(block.getYsize(), block.getZsize())) * .2);
                    if (box.intersects(OrientedBox.axisAligned(
                            new Vector3d(block.minX + inset, block.minY + inset, block.minZ + inset),
                            new Vector3d(block.maxX - inset, block.maxY - inset, block.maxZ - inset)))) return false;
                }
            if (support) {
                double floor = floor(naga, p.center().x, p.center().z, naga.getY());
                if (!Double.isFinite(floor)) return false;
                if (box.boundsMin().y - floor < .35) contacts++;
            }
            if (i > 0 && p.center().distanceTo(poses.get(i - 1).center()) > 4.5) return false;
        }
        return !support || contacts > 0;
    }
    public static boolean step(Naga naga, List<NagaCombat.PartPose> from, List<NagaCombat.PartPose> to) {
        return step(naga, from, to, 2);
    }
    public static boolean step(Naga naga, List<NagaCombat.PartPose> from, List<NagaCombat.PartPose> to, double maximumStep) {
        if (!clear(naga, to, true)) return false;
        if (from.size() != to.size()) return true;
        double maximum = 0;
        for (int i = 0; i < from.size(); i++) maximum = Math.max(maximum, from.get(i).center().distanceTo(to.get(i).center()));
        if (maximum > maximumStep) return false;
        int samples = Math.max(1, (int) Math.ceil(maximum / .3));
        for (int s = 1; s < samples; s++)
            if (!clear(naga, NagaCombat.interpolate(from, to, s / (double) samples), false)) return false;
        return true;
    }
}
