package dev.twilightwonderland.compat.mixin;

import dev.twilightwonderland.compat.CompatibilityStorageProbe;
import net.minecraft.world.level.chunk.storage.IOWorker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(IOWorker.class)
public abstract class CompatibilityIOCloseProbe {
    @Inject(method = "close", at = @At("HEAD"))
    private void compat$closing(CallbackInfo ci) { CompatibilityStorageProbe.closing((IOWorker) (Object) this); }
}
