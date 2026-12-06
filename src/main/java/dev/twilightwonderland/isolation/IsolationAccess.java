package dev.twilightwonderland.isolation;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.entity.Entity;
import java.util.concurrent.CompletableFuture;

public final class IsolationAccess {
    public interface Chunks {
        ServerLevel isolation$level();
        boolean isolation$hasChunks(IsolationArea area, int margin);
        CompletableFuture<Void> isolation$clearChunk(ChunkPos pos);
    }
    public interface Entities {
        boolean isolation$busy(IsolationArea area);
        IOWorker isolation$worker();
    }
    public interface Level {
        PersistentEntitySectionManager<Entity> isolation$entities();
        void isolation$clearStructureCache();
    }
    public interface Poi {
        CompletableFuture<Void> isolation$clearColumn(ChunkPos pos);
        CompletableFuture<Void> isolation$flush();
    }
    public interface Storage { IOWorker isolation$worker(); }
    public interface PoiCache { void isolation$forget(ChunkPos pos); }
    public interface StructureCache { void isolation$clear(); }
    private IsolationAccess() {}
}
