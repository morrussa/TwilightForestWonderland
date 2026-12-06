package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.IsolationAccess;
import it.unimi.dsi.fastutil.longs.*;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.storage.*;
import org.spongepowered.asm.mixin.*;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

@Mixin(SectionStorage.class)
public abstract class IsolationSectionStorageMixin implements IsolationAccess.Poi, IsolationAccess.Storage {
    @Shadow @Final private IOWorker worker;
    @Shadow @Final private Long2ObjectMap<Optional<Object>> storage;
    @Shadow @Final private LongLinkedOpenHashSet dirty;
    @Shadow @Final protected LevelHeightAccessor levelHeightAccessor;
    @Shadow protected abstract void onSectionLoad(long section);
    @Override public CompletableFuture<Void> isolation$clearColumn(ChunkPos pos) {
        if ((Object) this instanceof IsolationAccess.PoiCache cache) cache.isolation$forget(pos);
        for (int y = levelHeightAccessor.getMinSection(); y < levelHeightAccessor.getMaxSection(); y++) {
            long section = SectionPos.asLong(pos.x, y, pos.z);
            storage.put(section, Optional.empty());
            dirty.remove(section);
            onSectionLoad(section);
        }
        return worker.store(pos, null);
    }
    @Override public CompletableFuture<Void> isolation$flush() { return worker.synchronize(true); }
    @Override public IOWorker isolation$worker() { return worker; }
}
