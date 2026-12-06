package dev.twilightwonderland.compat;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.isolation.IsolationAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Observation only: diagnostic mixins do not cancel or change any storage operations. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class CompatibilityStorageProbe {
    private static final Set<IOWorker> closed = ConcurrentHashMap.newKeySet();
    private static final Map<IOWorker, String> names = new ConcurrentHashMap<>();
    @SubscribeEvent public static void loaded(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level)
            names.put(((IsolationAccess.Storage) level.getPoiManager()).isolation$worker(),
                    level + "@" + System.identityHashCode(level));
    }
    public static void closing(IOWorker worker) { closed.add(worker); }
    public static void reading(IOWorker worker, net.minecraft.world.level.ChunkPos pos) {
        if (closed.contains(worker))
            com.mojang.logging.LogUtils.getLogger().error("COMPAT_POI_READ_AFTER_CLOSE world={} pos={}",
                    names.getOrDefault(worker, "unlabelled"), pos, new IllegalStateException("Diagnostic call stack"));
    }
}
