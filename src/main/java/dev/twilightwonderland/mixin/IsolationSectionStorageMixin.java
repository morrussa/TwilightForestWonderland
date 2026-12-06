package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.IsolationAccess;
import dev.twilightwonderland.isolation.IsolationArea;
import it.unimi.dsi.fastutil.longs.*;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.storage.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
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
            Optional<Object> previous = storage.remove(section);
            dirty.remove(section);
            if (previous != null) onSectionLoad(section);
        }
        return worker.store(pos, null);
    }
    @Override public CompletableFuture<Void> isolation$flush() { return worker.synchronize(true); }
    @Override public int isolation$cachedSections(IsolationArea area) {
        int count = 0;
        for (long section : storage.keySet())
            if (area.contains(SectionPos.x(section), SectionPos.z(section))) count++;
        return count;
    }
    @Override public IOWorker isolation$worker() { return worker; }
    @Override public void isolation$evict(IsolationArea area) {
        for (int x = area.minX(); x <= area.maxX(); x++) for (int z = area.minZ(); z <= area.maxZ(); z++) {
            if ((Object) this instanceof IsolationAccess.PoiCache cache) cache.isolation$forget(new ChunkPos(x, z));
            for (int y = levelHeightAccessor.getMinSection(); y < levelHeightAccessor.getMaxSection(); y++) {
                long section = SectionPos.asLong(x, y, z);
                Optional<Object> previous = storage.remove(section);
                dirty.remove(section);
                if (previous != null) onSectionLoad(section);
            }
        }
    }
    @Inject(method = "getOrLoad", at = @At("HEAD"))
    private void isolation$awaitColumn(long section, CallbackInfoReturnable<Optional<Object>> cir) {
        if (levelHeightAccessor instanceof net.minecraft.server.level.ServerLevel level)
            dev.twilightwonderland.isolation.IsolationService.awaitReset(level,
                    new ChunkPos(SectionPos.x(section), SectionPos.z(section)));
    }
}
