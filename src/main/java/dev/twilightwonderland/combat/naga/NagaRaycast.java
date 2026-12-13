package dev.twilightwonderland.combat.naga;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import twilightforest.entity.boss.NagaSegment;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

public final class NagaRaycast {
    private NagaRaycast() {}

    public static boolean handles(Entity entity) {
        return entity instanceof NagaRemnant
                || entity instanceof WonderlandNaga n && n.isAlive() && n.twilightWonderland$combat().hasPose()
                || entity instanceof NagaSegment p && p.getParent() instanceof WonderlandNaga wn
                && wn.isAlive() && wn.twilightWonderland$combat().hasPose();
    }

    public static Optional<Vec3> clip(Entity entity, Vec3 from, Vec3 to) {
        if (entity instanceof NagaRemnant remnant) return remnant.ray(from, to);
        WonderlandNaga naga = entity instanceof WonderlandNaga wn
                ? wn : (WonderlandNaga) ((NagaSegment) entity).getParent();
        int part = 0;
        if (entity instanceof NagaSegment) {
            part = -1;
            var pieces = naga.getParts();
            if (pieces != null) {
                for (int i = 0; i < pieces.length; i++) {
                    if (pieces[i] == entity) part = i + 1;
                }
            }
        }
        return naga.twilightWonderland$combat().ray(part, from, to);
    }

    public static EntityHitResult cast(Level level, Entity source, Vec3 from, Vec3 to, AABB search,
                                       Predicate<Entity> predicate, double maximumSqr, float margin, boolean picking) {
        Set<Entity> candidates = new LinkedHashSet<>(level.getEntities(source, search, predicate));
        for (NagaRemnant remnant : level.getEntitiesOfClass(NagaRemnant.class, search.inflate(NagaDimensions.SEARCH_RADIUS))) {
            if (remnant != source && predicate.test(remnant)) candidates.add(remnant);
        }
        // Multipart centers can be far from the head/root; query the owning entity without loading chunks.
        for (WonderlandNaga naga : level.getEntitiesOfClass(WonderlandNaga.class, search.inflate(NagaDimensions.SEARCH_RADIUS))) {
            if (naga != source && predicate.test(naga)) candidates.add(naga);
            var parts = naga.getParts();
            if (parts != null) {
                for (var part : parts) {
                    if (part != source && predicate.test(part)) candidates.add(part);
                }
            }
        }
        EntityHitResult result = null;
        double best = maximumSqr;
        for (Entity candidate : candidates) {
            Optional<Vec3> hit;
            if (handles(candidate)) {
                hit = clip(candidate, from, to);
            } else {
                AABB box = candidate.getBoundingBox().inflate(picking ? candidate.getPickRadius() : margin);
                hit = box.contains(from) ? Optional.of(from) : box.clip(from, to);
            }
            if (hit.isEmpty()) continue;
            double distance = from.distanceToSqr(hit.get());
            if (distance > best || (result != null && distance == best)) continue;
            if (picking && candidate.getRootVehicle() == source.getRootVehicle() && !candidate.canRiderInteract() && distance > 0) continue;
            best = distance;
            result = new EntityHitResult(candidate, hit.get());
        }
        return result;
    }
}
