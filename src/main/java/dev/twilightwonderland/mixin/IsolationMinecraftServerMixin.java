package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.IsolationService;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.function.BooleanSupplier;
import java.util.ArrayList;

/** Includes sparse scenes in vanilla saving, task polling and server shutdown, without dimension registration. */
@Mixin(MinecraftServer.class)
public abstract class IsolationMinecraftServerMixin {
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
        if (forks.isEmpty()) return;
        var all = new ArrayList<ServerLevel>();
        cir.getReturnValue().forEach(all::add);
        all.addAll(forks);
        cir.setReturnValue(all);
    }
}
