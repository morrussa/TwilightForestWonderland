package dev.twilightwonderland.mixin;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes LivingEntity.actuallyHurt so Time Stop deferred bursts already validated by a multipart
 * boss's attackEntityFromPart (Vanilla EnderDragon & Twilight Forest Hydra) can finish damage
 * calculation without double-applying part armor multipliers or being dropped by parent.hurt().
 */
@Mixin(LivingEntity.class)
public interface LivingEntityHurtInvoker {

    @Invoker("actuallyHurt")
    void twilightWonderland$actuallyHurt(DamageSource source, float amount);
}
