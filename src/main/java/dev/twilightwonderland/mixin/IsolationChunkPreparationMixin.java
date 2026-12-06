package dev.twilightwonderland.mixin;

import com.mojang.datafixers.util.Either;
import dev.twilightwonderland.isolation.IsolationAccess;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import java.util.concurrent.CompletableFuture;

/** Server-thread scheduling entry point, deliberately bypassing getChunkFuture's managedBlock wrapper. */
@Mixin(ServerChunkCache.class)
public interface IsolationChunkPreparationMixin extends IsolationAccess.Preparation {
    @Invoker("getChunkFutureMainThread")
    CompletableFuture<Either<ChunkAccess, ChunkHolder.ChunkLoadingFailure>> isolation$request(
            int x, int z, ChunkStatus status, boolean create);
}
