package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.messenger.RabbitMessenger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
final class CompanionShots {
    private static final String SHOOTER_OWNER = "twilight_wonderland:companion_shooter_owner";

    static boolean protectedAlly(@Nullable WonderlandCompanion rabbit, @Nullable ServerPlayer owner, Entity entity) {
        if (entity instanceof PartEntity<?> part) entity = part.getParent();
        return entity instanceof Player || entity instanceof WonderlandCompanion || entity instanceof RabbitMessenger
                || (entity instanceof OwnableEntity pet && pet.getOwnerUUID() != null)
                || (owner != null && (owner.isAlliedTo(entity) || entity.isAlliedTo(owner)))
                || (rabbit != null && (rabbit.isAlliedTo(entity) || entity.isAlliedTo(rabbit)));
    }

    static boolean clearLane(WonderlandCompanion rabbit, ServerPlayer owner, LivingEntity target, Vec3 origin) {
        Vec3 aim = target.position().add(0, target.getBbHeight() * 0.5, 0);
        if (intercepts(owner.getBoundingBox(), origin, aim)) return false;
        for (Entity entity : rabbit.level().getEntities(rabbit, new AABB(origin, aim).inflate(0.5),
                e -> !e.isSpectator() && e.canBeHitByProjectile() && protectedAlly(rabbit, owner, e))) {
            if (intercepts(entity.getBoundingBox(), origin, aim)) return false;
        }
        return true;
    }

    private static boolean intercepts(AABB bounds, Vec3 origin, Vec3 aim) {
        AABB margin = bounds.inflate(0.25);
        return margin.contains(origin) || margin.clip(origin, aim).isPresent();
    }

    static void launch(WonderlandCompanion rabbit, Projectile projectile) {
        // A shot can still be in flight after its shooter is recalled or changes dimension.
        rabbit.ownerId().ifPresent(id -> projectile.getPersistentData().putUUID(SHOOTER_OWNER, id));
        rabbit.level().addFreshEntity(projectile);
    }

    @SubscribeEvent
    public static void onImpact(ProjectileImpactEvent event) {
        Projectile shot = event.getProjectile();
        if (!(shot.level() instanceof ServerLevel server)
                || !(event.getRayTraceResult() instanceof EntityHitResult hit)) return;

        WonderlandCompanion rabbit = shot.getOwner() instanceof WonderlandCompanion shooter ? shooter : null;
        boolean fromRabbit = shot.getPersistentData().hasUUID(SHOOTER_OWNER);
        if (rabbit == null && !fromRabbit) return;

        ServerPlayer owner = rabbit != null ? rabbit.resolveOwner()
                : server.getServer().getPlayerList().getPlayer(shot.getPersistentData().getUUID(SHOOTER_OWNER));
        if (protectedAlly(rabbit, owner, hit.getEntity())) {
            event.setImpactResult(ProjectileImpactEvent.ImpactResult.SKIP_ENTITY);
        }
    }

    private CompanionShots() {}
}
