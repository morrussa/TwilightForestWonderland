package dev.twilightwonderland.mixin;

import dev.twilightwonderland.combat.naga.NagaRaycast;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;

/** The animated head can extend beyond the root's locomotion box. Preserve vanilla reach. */
@Mixin(Player.class)
public abstract class PlayerNagaReachMixin {
    public boolean isCloseEnough(Entity entity, double distance) {
        Player player = (Player) (Object) this;
        if (NagaRaycast.handles(entity)) {
            Vec3 from = player.getEyePosition();
            return distance > 0 && NagaRaycast.clip(entity, from,
                    from.add(player.getViewVector(1).scale(distance))).isPresent();
        }
        return entity.getBoundingBox().inflate(entity.getPickRadius())
                .distanceToSqr(player.getEyePosition()) < distance * distance;
    }
}
