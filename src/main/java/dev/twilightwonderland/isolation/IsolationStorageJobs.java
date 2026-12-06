package dev.twilightwonderland.isolation;

import net.minecraft.nbt.*;
import net.minecraft.nbt.visitors.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.IOWorker;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.*;

/** Bounded I/O fan-out; callbacks never touch live world objects. */
public final class IsolationStorageJobs {
    public static <T> CompletableFuture<Void> batches(List<T> values, Function<T, CompletableFuture<?>> action) {
        CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);
        for (int start = 0; start < values.size(); start += 16) {
            List<T> batch = values.subList(start, Math.min(start + 16, values.size()));
            chain = chain.thenCompose(ignored -> CompletableFuture.allOf(
                    batch.stream().map(action).toArray(CompletableFuture[]::new)));
        }
        return chain;
    }
    public static CompletableFuture<Void> scan(IOWorker worker, List<ChunkPos> positions,
                                                FieldSelector field, Consumer<CompoundTag> consume) {
        return batches(positions, pos -> {
            CollectFields visitor = new CollectFields(field);
            return worker.scanChunk(pos, visitor).thenRun(() -> {
                if (visitor.getResult() instanceof CompoundTag tag) consume.accept(tag);
            });
        });
    }
    public static CompletableFuture<Void> erase(IOWorker worker, List<ChunkPos> positions) {
        return batches(positions, pos -> worker.store(pos, null));
    }
    private IsolationStorageJobs() {}
}
