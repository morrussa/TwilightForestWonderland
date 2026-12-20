package dev.twilightwonderland.mixin;

import dev.twilightwonderland.client.lake.PastWatchClient;
import dev.twilightwonderland.client.timestop.ClientTimeStopState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suspends client-side entity tick updates inside an active spherical Time Stop domain so
 * mob animations, limbs, projectiles, and boss parts freeze completely still without jitter.
 */
@Mixin(ClientLevel.class)
public abstract class TimeStopClientLevelMixin {

    @Shadow protected abstract void tickPassenger(Entity vehicle, Entity passenger);

    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$freezeClientEntityInTimeStop(Entity entity, CallbackInfo ci) {
        if (ClientTimeStopState.isEntityFrozen(entity) || PastWatchClient.skipPhysics(entity)) {
            twilightWonderland$suspendTick(entity, ci);
        }
    }

    @Inject(method = "tickPassenger", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$freezeClientPassengerInTimeStop(Entity vehicle, Entity passenger, CallbackInfo ci) {
        if (passenger.getVehicle() == vehicle && ClientTimeStopState.isEntityFrozen(passenger)) {
            twilightWonderland$suspendTick(passenger, ci);
        }
    }

    private void twilightWonderland$suspendTick(Entity entity, CallbackInfo ci) {
        if (entity instanceof LivingEntity living && living.hurtTime > 0) living.hurtTime--;
        for (Entity rider : entity.getPassengers()) tickPassenger(entity, rider);
        ci.cancel();
    }
}
