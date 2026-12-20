package dev.twilightwonderland.mixin;

import dev.twilightwonderland.lake.PastWatchRewind;
import dev.twilightwonderland.timestop.TimeStopSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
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

    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$freezeEntityInTimeStop(Entity entity, CallbackInfo ci) {
        if (TimeStopSystem.isEntityFrozen(entity)) {
            TimeStopSystem.recordFrozenAnchor(entity);
            ci.cancel();
        } else if (PastWatchRewind.playing(entity)) {
            // The watch owns only this movement; it doesn't participate in Time Stop's deferred damage.
            ci.cancel();
        }
    }

    @Inject(method = "tickPassenger", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$freezePassengerInTimeStop(Entity vehicle, Entity passenger, CallbackInfo ci) {
        if (TimeStopSystem.isEntityFrozen(passenger)) {
            TimeStopSystem.recordFrozenAnchor(passenger);
            ci.cancel();
        }
    }
}
