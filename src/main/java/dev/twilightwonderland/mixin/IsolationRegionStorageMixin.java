package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.*;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.*;
import org.spongepowered.asm.mixin.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Called only on this storage's IOWorker. Missing files are never opened/created by enumeration. */
@Mixin(RegionFileStorage.class)
public abstract class IsolationRegionStorageMixin implements IsolationAccess.RegionStorage {
    @Shadow @Final private Path folder;
    @Shadow @Final private Long2ObjectLinkedOpenHashMap<RegionFile> regionCache;
    @Shadow protected abstract RegionFile getRegionFile(ChunkPos pos) throws IOException;
    @Override public Set<ChunkPos> isolation$existing(IsolationArea area) throws IOException {
        Set<ChunkPos> result = new LinkedHashSet<>();
        for (int rx = area.minX() >> 5; rx <= area.maxX() >> 5; rx++)
            for (int rz = area.minZ() >> 5; rz <= area.maxZ() >> 5; rz++) {
                if (!regionCache.containsKey(ChunkPos.asLong(rx, rz))
                        && !Files.exists(folder.resolve("r." + rx + "." + rz + ".mca"))) continue;
                RegionFile file = getRegionFile(new ChunkPos(rx << 5, rz << 5));
                for (int x = Math.max(area.minX(), rx << 5); x <= Math.min(area.maxX(), (rx << 5) + 31); x++)
                    for (int z = Math.max(area.minZ(), rz << 5); z <= Math.min(area.maxZ(), (rz << 5) + 31); z++) {
                        ChunkPos pos = new ChunkPos(x, z);
                        if (file.hasChunk(pos)) result.add(pos);
                    }
            }
        return result;
    }
}
