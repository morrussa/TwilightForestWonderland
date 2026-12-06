package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.*;
import it.unimi.dsi.fastutil.longs.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.*;
import java.util.concurrent.CompletableFuture;

@Mixin(ChunkMap.class)
public abstract class IsolationChunkMapMixin implements IsolationAccess.Chunks {
    @Shadow @Final private ServerLevel level;
    @Shadow @Final private Long2ObjectLinkedOpenHashMap<ChunkHolder> updatingChunkMap;
    @Shadow private volatile Long2ObjectLinkedOpenHashMap<ChunkHolder> visibleChunkMap;
    @Shadow @Final private Long2ObjectLinkedOpenHashMap<ChunkHolder> pendingUnloads;
    @Shadow @Final private Long2ByteMap chunkTypeCache;
    @Shadow @Final private Long2LongMap chunkSaveCooldowns;
    @Shadow @Final private net.minecraft.util.thread.BlockableEventLoop<Runnable> mainThreadExecutor;
    @Override public ServerLevel isolation$level() { return level; }
    @Override public boolean isolation$hasChunks(IsolationArea area, int margin) {
        for (var map : java.util.List.of(updatingChunkMap, visibleChunkMap, pendingUnloads))
            for (long key : map.keySet()) {
                ChunkPos p = new ChunkPos(key);
                if (p.x >= area.minX() - margin && p.x <= area.maxX() + margin
                        && p.z >= area.minZ() - margin && p.z <= area.maxZ() + margin) return true;
            }
        return false;
    }
    @Override public CompletableFuture<Void> isolation$clearChunk(ChunkPos pos) {
        chunkTypeCache.remove(pos.toLong());
        chunkSaveCooldowns.remove(pos.toLong());
        return ((IsolationAccess.Storage) this).isolation$worker().store(pos, null);
    }
    @Override public void isolation$forget(IsolationArea area) {
        for (int x = area.minX(); x <= area.maxX(); x++) for (int z = area.minZ(); z <= area.maxZ(); z++) {
            long key = ChunkPos.asLong(x, z);
            chunkTypeCache.remove(key);
            chunkSaveCooldowns.remove(key);
        }
    }
    @Override public java.util.concurrent.Executor isolation$executor() { return mainThreadExecutor; }
    @Override public void isolation$await(CompletableFuture<?> completion) {
        mainThreadExecutor.managedBlock(completion::isDone);
        completion.join();
    }
    @Override public int[] isolation$loadCounts() {
        int blockEntities = 0;
        for (ChunkHolder holder : visibleChunkMap.values()) {
            var chunk = holder.getFullChunk();
            if (chunk != null) blockEntities += chunk.getBlockEntities().size();
        }
        return new int[]{updatingChunkMap.size() + pendingUnloads.size(), blockEntities};
    }
}
