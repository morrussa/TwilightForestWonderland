package dev.twilightwonderland.mixin;

import com.mojang.datafixers.util.Either;
import dev.twilightwonderland.isolation.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.*;
import org.spongepowered.asm.mixin.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

@Mixin(IOWorker.class)
public abstract class IsolationIOWorkerMixin implements IsolationAccess.Worker {
    @Shadow @Final private RegionFileStorage storage;
    @Shadow @Final private Map<ChunkPos, ?> pendingWrites;
    @Shadow protected abstract <T> CompletableFuture<T> submitTask(Supplier<Either<T, Exception>> task);
    @Override public CompletableFuture<List<ChunkPos>> isolation$existing(IsolationArea area) {
        return submitTask(() -> {
            try {
                Set<ChunkPos> positions = ((IsolationAccess.RegionStorage) (Object) storage).isolation$existing(area);
                // Include queued writes as well as disk headers; scanChunk/loadAsync resolves their latest values.
                for (ChunkPos pos : pendingWrites.keySet()) if (area.contains(pos.x, pos.z)) positions.add(pos);
                return Either.left(List.copyOf(positions));
            } catch (Exception e) { return Either.right(e); }
        });
    }
}
