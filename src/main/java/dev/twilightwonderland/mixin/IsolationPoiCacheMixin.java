package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.IsolationAccess;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.*;

@Mixin(PoiManager.class)
public abstract class IsolationPoiCacheMixin implements IsolationAccess.PoiCache {
    @Shadow @Final private LongSet loadedChunks;
    @Override public void isolation$forget(ChunkPos pos) { loadedChunks.remove(pos.toLong()); }
}
