package dev.twilightwonderland.charcoal;

import dev.twilightwonderland.combat.naga.NagaRaycast;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;

import javax.annotation.Nullable;

/** Keep the actual struck part, not just its owner. A Naga tail must not turn into a head hit. */
record CharcoalTarget(Entity part, LivingEntity owner) {
    @Nullable
    static CharcoalTarget pick(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 ray = player.getLookAngle().scale(Identification.RANGE);
        Vec3 end = player.level().clip(new ClipContext(eye, eye.add(ray), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getLocation();
        var hit = NagaRaycast.cast(player.level(), player, eye, end,
                player.getBoundingBox().expandTowards(ray).inflate(1),
                e -> e.isPickable() && !e.isSpectator() && !e.isInvisibleTo(player),
                eye.distanceToSqr(end), 0, true);
        if (hit == null) return null;
        Entity part = hit.getEntity();
        Entity root = part instanceof PartEntity<?> segment ? segment.getParent() : part;
        if (!(root instanceof LivingEntity living)) return null;
        var lock = new CharcoalTarget(part, living);
        return lock.visible(player) ? lock : null;
    }

    boolean visible(ServerPlayer player) {
        return owner != player && owner.isAlive() && part.isAlive() && !part.isRemoved()
                && owner.level() == player.level() && part.level() == player.level()
                && !owner.isSpectator() && !owner.isInvisibleTo(player)
                && (!(owner instanceof Player other) || player.canHarmPlayer(other))
                && player.distanceToSqr(part) <= Identification.RANGE * Identification.RANGE
                && player.hasLineOfSight(part);
    }
}
