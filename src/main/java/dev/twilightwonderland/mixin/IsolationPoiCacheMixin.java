package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.IsolationAccess;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PoiManager.class)
public abstract class IsolationPoiCacheMixin implements IsolationAccess.PoiCache {
    @Shadow @Final private LongSet loadedChunks;
    @Unique private boolean isolation$retired;
    @Override public void isolation$forget(ChunkPos pos) { loadedChunks.remove(pos.toLong()); }
    @Override public void isolation$retire() { isolation$retired = true; }

    // ServerLevel queues POI updates on the server executor. A queued add/remove
    // must not join a read from a fork's already closed IOWorker.
    @Inject(method = {"add", "remove"}, at = @At("HEAD"), cancellable = true)
    private void isolation$ignoreRetiredUpdate(CallbackInfo ci) {
        if (isolation$retired) ci.cancel();
    }
}
