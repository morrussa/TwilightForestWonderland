package dev.twilightwonderland.compat.mixin;

import dev.twilightwonderland.compat.CompatibilityStorageProbe;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SectionStorage.class)
public abstract class CompatibilityPoiReadProbe {
    @Shadow @Final private IOWorker worker;
    @Inject(method = "readColumn", at = @At("HEAD"))
    private void compat$reading(ChunkPos pos, CallbackInfo ci) { CompatibilityStorageProbe.reading(worker, pos); }
}
