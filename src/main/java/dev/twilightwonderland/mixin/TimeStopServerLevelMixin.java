package dev.twilightwonderland.mixin;

import dev.twilightwonderland.lake.PastWatchRewind;
import dev.twilightwonderland.timestop.TimeStopSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suspends server-side entity ticking (Vanilla & Twilight Forest mobs, bosses, multipart parents,
 * projectiles, falling blocks, item entities) inside an active spherical Time Stop domain while
 * preserving their velocity/state for exact resumption when time restarts.
 */
@Mixin(ServerLevel.class)
public abstract class TimeStopServerLevelMixin {

    @Shadow protected abstract void tickPassenger(Entity vehicle, Entity passenger);

    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$freezeEntityInTimeStop(Entity entity, CallbackInfo ci) {
        if (TimeStopSystem.freezeAndAnchor(entity) || PastWatchRewind.playing(entity))
            twilightWonderland$suspendTick(entity, ci);
    }

    @Inject(method = "tickPassenger", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$freezePassengerInTimeStop(Entity vehicle, Entity passenger, CallbackInfo ci) {
        if (passenger.getVehicle() == vehicle && TimeStopSystem.freezeAndAnchor(passenger))
            twilightWonderland$suspendTick(passenger, ci);
    }

    private void twilightWonderland$suspendTick(Entity entity, CallbackInfo ci) {
        // Native hits (including during rewind) must not gain up to 7 seconds of extra i-frames.
        if (entity instanceof LivingEntity living && living.invulnerableTime > 0) living.invulnerableTime--;
        // Vanilla only ticks passengers from the vehicle. Let each rider make its own decision.
        for (Entity rider : entity.getPassengers()) tickPassenger(entity, rider);
        ci.cancel();
    }
}
