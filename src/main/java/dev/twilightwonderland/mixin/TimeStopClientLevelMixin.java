package dev.twilightwonderland.mixin;

import dev.twilightwonderland.client.lake.PastWatchClient;
import dev.twilightwonderland.client.timestop.ClientTimeStopState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suspends client-side entity tick updates inside an active spherical Time Stop domain so
 * mob animations, limbs, projectiles, and boss parts freeze completely still without jitter.
 */
@Mixin(ClientLevel.class)
public abstract class TimeStopClientLevelMixin {

    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$freezeClientEntityInTimeStop(Entity entity, CallbackInfo ci) {
        if (ClientTimeStopState.isEntityFrozen(entity) || PastWatchClient.skipPhysics(entity)) {
            ci.cancel();
        }
    }

    @Inject(method = "tickPassenger", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$freezeClientPassengerInTimeStop(Entity vehicle, Entity passenger, CallbackInfo ci) {
        if (ClientTimeStopState.isEntityFrozen(passenger)) {
            ci.cancel();
        }
    }
}
