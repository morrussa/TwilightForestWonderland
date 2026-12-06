package dev.twilightwonderland.mixin;

import dev.twilightwonderland.combat.naga.NagaTailImpact;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityNagaImpactMixin implements NagaTailImpact.Tracked {
    @Unique private NagaTailImpact.Launch twilightWonderland$tailImpact;

    @Override public void twilightWonderland$tailLaunch(NagaTailImpact.Launch launch) {
        twilightWonderland$tailImpact = launch;
    }

    @Inject(method = "collide", at = @At("RETURN"))
    private void twilightWonderland$tailWallContact(Vec3 requested, CallbackInfoReturnable<Vec3> cir) {
        if (twilightWonderland$tailImpact != null && (Object)this instanceof LivingEntity living
                && NagaTailImpact.collide(living, twilightWonderland$tailImpact, requested, cir.getReturnValue()))
            twilightWonderland$tailImpact = null;
    }
}
