package dev.twilightwonderland.mixin;

import dev.twilightwonderland.companion.SevenCursesWatch;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Reports players as invulnerable to non-GENERIC_KILL sources while Stage VI's 10-second
 * Zero-Hour Phase Invulnerability is active.
 */
@Mixin(value = Entity.class, priority = 2000)
public abstract class EntityWatchMixin {
    @Inject(method = "isInvulnerableTo", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$phaseInvulnerableTo(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerPlayer player
                && SevenCursesWatch.isPhaseInvulnerable(player)
                && !source.is(DamageTypes.GENERIC_KILL)) {
            cir.setReturnValue(true);
        }
    }
}
