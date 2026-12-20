package dev.twilightwonderland.lake;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionAI;
import dev.twilightwonderland.config.WonderlandConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.SpectralArrow;
import net.minecraft.world.entity.projectile.ThrownEgg;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;

/** The reticle and the server use the same pick. Small things such as dropped items aren't vanilla pickable. */
public final class PastWatchTarget {
    public static final int RANGE = 24;

    public static boolean holding(Player player) {
        return player.getMainHandItem().getItem() instanceof PastWatchItem
                || player.getOffhandItem().getItem() instanceof PastWatchItem;
    }

    static boolean eligible(Entity e) {
        if (!e.isAlive() || e.isRemoved() || e.isPassenger() || e.isVehicle() || e.isMultipartEntity()
                || e.isInvulnerable() || e.noPhysics || e.isSpectator() || WonderlandConfig.watchExempt(e.getType())) return false;
        if (e instanceof Mob mob) {
            var type = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
            return type != null && !type.getNamespace().equals(TwilightWonderland.MOD_ID)
                    && !mob.isLeashed() && !mob.isSleeping() && !CompanionAI.isBossEntity(mob);
        }
        return e instanceof ItemEntity || e instanceof FallingBlockEntity || e instanceof Arrow
                || e instanceof SpectralArrow || e instanceof Snowball || e instanceof ThrownEgg;
    }

    @Nullable
    public static Entity pick(Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 ray = player.getLookAngle().scale(RANGE);
        var level = player.level();
        Vec3 end = level.clip(new ClipContext(eye, eye.add(ray), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getLocation();
        double best = eye.distanceToSqr(end);
        Entity picked = null;
        for (var entity : level.getEntities(player, player.getBoundingBox().expandTowards(ray).inflate(1))) {
            if (entity.isSpectator() || entity.isInvisibleTo(player)
                    || (!entity.isPickable() && !eligible(entity))) continue;
            var box = entity.getBoundingBox().inflate(entity instanceof Mob ? 0.08 : 0.18);
            Vec3 hit = box.contains(eye) ? eye : box.clip(eye, end).orElse(null);
            if (hit != null && eye.distanceToSqr(hit) < best && player.hasLineOfSight(entity)) {
                best = eye.distanceToSqr(hit);
                picked = entity;
            }
        }
        return picked != null && eligible(picked) ? picked : null;
    }

    private PastWatchTarget() {}
}
