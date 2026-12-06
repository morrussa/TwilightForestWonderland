package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.IsolationAccess;
import net.minecraft.world.level.chunk.storage.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityStorage.class)
public abstract class IsolationEntityStorageMixin implements IsolationAccess.Storage {
    @Shadow @Final private IOWorker worker;
    @Shadow @Final private net.minecraft.server.level.ServerLevel level;
    @Shadow public abstract java.util.concurrent.CompletableFuture<net.minecraft.world.level.entity.ChunkEntities<net.minecraft.world.entity.Entity>>
            loadEntities(net.minecraft.world.level.ChunkPos pos);
    @Override public IOWorker isolation$worker() { return worker; }
    @Inject(method = "loadEntities", at = @At("HEAD"), cancellable = true)
    private void isolation$awaitEntities(net.minecraft.world.level.ChunkPos pos,
            CallbackInfoReturnable<java.util.concurrent.CompletableFuture<net.minecraft.world.level.entity.ChunkEntities<net.minecraft.world.entity.Entity>>> cir) {
        var barrier = dev.twilightwonderland.isolation.IsolationService.readBarrier(level, pos);
        if (barrier != null) cir.setReturnValue(barrier.thenCompose(ignored -> loadEntities(pos)));
    }
}
