package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.config.NagaStartupConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import twilightforest.entity.boss.Naga;
import twilightforest.entity.boss.NagaSegment;

import java.util.*;
import java.util.function.Predicate;

public final class NagaRaycast {
    private NagaRaycast() {}
    public static boolean handles(Entity entity) {
        if (!NagaStartupConfig.enabled()) return false;
        return entity instanceof NagaRemnant||entity instanceof Naga n && n.isAlive() && ((NagaAccess) n).twilightWonderland$combat().hasPose()
                || entity instanceof NagaSegment p && p.getParent().isAlive()
                && ((NagaAccess) p.getParent()).twilightWonderland$combat().hasPose();
    }
    public static Optional<Vec3> clip(Entity entity, Vec3 from, Vec3 to) {
        if(entity instanceof NagaRemnant remnant)return remnant.ray(from,to);
        Naga naga = entity instanceof Naga n ? n : ((NagaSegment) entity).getParent();
        int part = 0;
        if (entity instanceof NagaSegment) {
            part = -1;
            var pieces = naga.getParts();
            if (pieces != null) for (int i = 0; i < pieces.length; i++) if (pieces[i] == entity) part = i + 1;
        }
        return ((NagaAccess) naga).twilightWonderland$combat().ray(part, from, to);
    }
    public static EntityHitResult cast(Level level, Entity source, Vec3 from, Vec3 to, AABB search,
                                       Predicate<Entity> predicate, double maximumSqr, float margin, boolean picking) {
        Set<Entity> candidates = new LinkedHashSet<>(level.getEntities(source, search, predicate));
        for(NagaRemnant remnant:level.getEntitiesOfClass(NagaRemnant.class,search.inflate(NagaDimensions.SEARCH_RADIUS)))
            if(remnant!=source&&predicate.test(remnant))candidates.add(remnant);
        // Multipart centers can be far from the head/root; query the owning entity without loading chunks.
        for (Naga naga : level.getEntitiesOfClass(Naga.class, search.inflate(NagaDimensions.SEARCH_RADIUS))) {
            if (naga != source && predicate.test(naga)) candidates.add(naga);
            var parts = naga.getParts();
            if (parts != null) for (var part : parts) if (part != source && predicate.test(part)) candidates.add(part);
        }
        EntityHitResult result = null;
        double best = maximumSqr;
        for (Entity candidate : candidates) {
            Optional<Vec3> hit;
            if (handles(candidate)) hit = clip(candidate, from, to);
            else {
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
