package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.*;
import it.unimi.dsi.fastutil.longs.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.entity.*;
import org.spongepowered.asm.mixin.*;

import java.util.Queue;

@Mixin(PersistentEntitySectionManager.class)
public abstract class IsolationEntityManagerMixin implements IsolationAccess.Entities {
    @Shadow @Final private EntityPersistentStorage<?> permanentStorage;
    @Shadow @Final private Long2ObjectMap<?> chunkLoadStatuses;
    @Shadow @Final private LongSet chunksToUnload;
    @Shadow @Final private Queue<? extends ChunkEntities<?>> loadingInbox;
    @Override public boolean isolation$busy(IsolationArea area) {
        for (long key : chunkLoadStatuses.keySet()) {
            ChunkPos pos = new ChunkPos(key);
            if (area.contains(pos.x, pos.z)) return true;
        }
        for (long key : chunksToUnload) {
            ChunkPos pos = new ChunkPos(key);
            if (area.contains(pos.x, pos.z)) return true;
        }
        return loadingInbox.stream().anyMatch(chunk -> area.contains(chunk.getPos().x, chunk.getPos().z));
    }
    @Override public IOWorker isolation$worker() { return ((IsolationAccess.Storage) permanentStorage).isolation$worker(); }
}
