package dev.twilightwonderland.isolation;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.entity.Entity;
import java.util.concurrent.CompletableFuture;

public final class IsolationAccess {
    public interface Preparation {
        CompletableFuture<com.mojang.datafixers.util.Either<net.minecraft.world.level.chunk.ChunkAccess,
                net.minecraft.server.level.ChunkHolder.ChunkLoadingFailure>> isolation$request(
                int x, int z, net.minecraft.world.level.chunk.ChunkStatus status, boolean create);
    }
    public interface Chunks {
        ServerLevel isolation$level();
        boolean isolation$hasChunks(IsolationArea area, int margin);
        CompletableFuture<Void> isolation$clearChunk(ChunkPos pos);
        void isolation$forget(IsolationArea area);
        java.util.concurrent.Executor isolation$executor();
        void isolation$await(CompletableFuture<?> completion);
        int[] isolation$loadCounts();
    }
    public interface Entities {
        boolean isolation$busy(IsolationArea area);
        IOWorker isolation$worker();
    }
    public interface Level {
        PersistentEntitySectionManager<Entity> isolation$entities();
        void isolation$clearStructureCache(IsolationArea area);
    }
    public interface Poi {
        CompletableFuture<Void> isolation$clearColumn(ChunkPos pos);
        CompletableFuture<Void> isolation$flush();
        int isolation$cachedSections(IsolationArea area);
        void isolation$evict(IsolationArea area);
    }
    public interface Storage { IOWorker isolation$worker(); }
    public interface Worker {
        CompletableFuture<java.util.List<ChunkPos>> isolation$existing(IsolationArea area);
    }
    public interface RegionStorage {
        java.util.Set<ChunkPos> isolation$existing(IsolationArea area) throws java.io.IOException;
    }
    public interface PoiCache {
        void isolation$forget(ChunkPos pos);
        void isolation$retire();
    }
    public interface StructureCache { void isolation$clear(IsolationArea area); }
    private IsolationAccess() {}
}
