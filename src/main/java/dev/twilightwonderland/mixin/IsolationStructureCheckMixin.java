package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.IsolationAccess;
import dev.twilightwonderland.isolation.IsolationArea;
import net.minecraft.world.level.ChunkPos;
import it.unimi.dsi.fastutil.longs.*;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.world.level.levelgen.structure.*;
import org.spongepowered.asm.mixin.*;
import java.util.Map;

@Mixin(StructureCheck.class)
public abstract class IsolationStructureCheckMixin implements IsolationAccess.StructureCache {
    @Shadow @Final private Long2ObjectMap<Object2IntMap<Structure>> loadedChunks;
    @Shadow @Final private Map<Structure, Long2BooleanMap> featureChecks;
    @Override public void isolation$clear(IsolationArea area) {
        // Probe the bounded region instead of traversing every structure ever queried in this level.
        for (int x = area.minX(); x <= area.maxX(); x++) for (int z = area.minZ(); z <= area.maxZ(); z++) {
            long key = ChunkPos.asLong(x, z);
            loadedChunks.remove(key);
            for (Long2BooleanMap checks : featureChecks.values()) checks.remove(key);
        }
    }
}
