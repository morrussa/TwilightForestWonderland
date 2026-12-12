package dev.twilightwonderland.mixin;

import dev.twilightwonderland.timestop.TimeStopSystem;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Records the exact entity (including Forge PartEntity sub-hitboxes such as Hydra heads) targeted
 * by Player.attack so deferred Time Stop bursts replay onto the struck part rather than the parent.
 */
@Mixin(Player.class)
public abstract class TimeStopPlayerAttackMixin {

    @Inject(method = "attack", at = @At("HEAD"))
    private void twilightWonderland$pushDirectHitTarget(Entity target, CallbackInfo ci) {
        TimeStopSystem.setDirectHitTarget(target);
    }

    @Inject(method = "attack", at = @At("RETURN"))
    private void twilightWonderland$clearDirectHitTarget(Entity target, CallbackInfo ci) {
        TimeStopSystem.clearDirectHitTarget();
    }
}
