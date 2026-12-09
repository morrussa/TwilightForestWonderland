package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.IsolationService;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.function.BooleanSupplier;
import java.util.ArrayList;

/** Includes sparse scenes in vanilla saving, task polling and server shutdown, without dimension registration. */
@Mixin(MinecraftServer.class)
public abstract class IsolationMinecraftServerMixin {
    @Unique private java.util.Collection<?> isolation$lastForks;
    @Unique private java.util.List<ServerLevel> isolation$allLevels;
    @Inject(method = "markWorldsDirty", remap = false, at = @At("HEAD"))
    private void isolation$invalidateLevels(CallbackInfo ci) { isolation$allLevels = null; }
    @Inject(method = "prepareLevels", at = @At("HEAD"))
    private void isolation$recover(CallbackInfo ci) {
        // Forge 47.4.29 can post a null LevelEvent.Load for a custom dimension. At this point
        // registered levels are available, but vanilla has not restored their forced chunks yet.
        IsolationService.recoverExisting((MinecraftServer) (Object) this);
    }
    @Inject(method = "tickServer", at = @At("HEAD"))
    private void isolation$startTick(BooleanSupplier haveTime, CallbackInfo ci) {
        IsolationService.tickStarted((MinecraftServer) (Object) this);
    }
    @Inject(method = "tickServer", at = @At("RETURN"))
    private void isolation$finishTick(BooleanSupplier haveTime, CallbackInfo ci) {
        IsolationService.tickFinished((MinecraftServer) (Object) this);
    }
    @Inject(method = "getAllLevels", at = @At("RETURN"), cancellable = true)
    private void isolation$worlds(CallbackInfoReturnable<Iterable<ServerLevel>> cir) {
        var forks = IsolationService.levels((MinecraftServer) (Object) this);
        if (forks.isEmpty()) { isolation$allLevels = null; isolation$lastForks = null; return; }
        if (isolation$allLevels != null && forks == isolation$lastForks) {
            cir.setReturnValue(isolation$allLevels); return;
        }
        var all = new ArrayList<ServerLevel>();
        cir.getReturnValue().forEach(all::add);
        all.addAll(forks);
        isolation$lastForks = forks;
        isolation$allLevels = java.util.List.copyOf(all);
        cir.setReturnValue(isolation$allLevels);
    }
}
