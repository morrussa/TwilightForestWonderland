package dev.twilightwonderland.mixin;

import dev.twilightwonderland.combat.naga.NagaDimensions;
import dev.twilightwonderland.combat.naga.NagaRaycast;
import dev.twilightwonderland.combat.naga.NagaRemnant;
import dev.twilightwonderland.combat.naga.WonderlandNaga;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Predicate;

@Mixin(ProjectileUtil.class)
public abstract class ProjectileUtilNagaMixin {
    @Inject(method = "getEntityHitResult(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;D)Lnet/minecraft/world/phys/EntityHitResult;",
            at = @At("HEAD"), cancellable = true)
    private static void twilightWonderland$pick(Entity source, Vec3 from, Vec3 to, AABB box,
                                               Predicate<Entity> predicate, double distance,
                                               CallbackInfoReturnable<EntityHitResult> cir) {
        if (!source.level().getEntitiesOfClass(WonderlandNaga.class, box.inflate(NagaDimensions.SEARCH_RADIUS)).isEmpty()
                || !source.level().getEntitiesOfClass(NagaRemnant.class, box.inflate(NagaDimensions.SEARCH_RADIUS)).isEmpty()) {
            cir.setReturnValue(NagaRaycast.cast(source.level(), source, from, to, box, predicate, distance, 0, true));
        }
    }

    @Inject(method = "getEntityHitResult(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;F)Lnet/minecraft/world/phys/EntityHitResult;",
            at = @At("HEAD"), cancellable = true)
    private static void twilightWonderland$projectile(Level level, Entity source, Vec3 from, Vec3 to, AABB box,
                                                     Predicate<Entity> predicate, float margin,
                                                     CallbackInfoReturnable<EntityHitResult> cir) {
        if (!level.getEntitiesOfClass(WonderlandNaga.class, box.inflate(NagaDimensions.SEARCH_RADIUS)).isEmpty()
                || !level.getEntitiesOfClass(NagaRemnant.class, box.inflate(NagaDimensions.SEARCH_RADIUS)).isEmpty()) {
            cir.setReturnValue(NagaRaycast.cast(level, source, from, to, box, predicate, Double.MAX_VALUE, margin, false));
        }
    }
}
