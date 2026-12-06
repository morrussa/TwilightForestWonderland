package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.chunk.storage.IOWorker;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

@Mixin(ChunkStorage.class)
public abstract class IsolationChunkStorageMixin implements IsolationAccess.Storage {
    @Shadow @Final private IOWorker worker;
    @Override public IOWorker isolation$worker() { return worker; }
    @Inject(method = "read", at = @At("HEAD"), cancellable = true)
    private void isolation$awaitReset(ChunkPos pos, CallbackInfoReturnable<CompletableFuture<Optional<CompoundTag>>> cir) {
        if ((Object) this instanceof IsolationAccess.Chunks chunks) {
            CompletableFuture<Void> barrier = IsolationService.readBarrier(chunks.isolation$level(), pos);
            if (barrier != null) cir.setReturnValue(barrier.thenCompose(ignored -> worker.loadAsync(pos)));
        }
    }
}
