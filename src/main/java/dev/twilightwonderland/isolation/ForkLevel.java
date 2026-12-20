package dev.twilightwonderland.isolation;

import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.resources.RegistryOps;
import com.mojang.serialization.JsonOps;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.ServerLevelData;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

/** Same dimension identity and logical coordinates, separate mutable world state and sparse storage. */
public final class ForkLevel extends ServerLevel {
    public final UUID branch;
    public final IsolationArea area;
    public final long epoch;
    private final LevelStorageSource.LevelStorageAccess storage;
    private boolean closed;
    private static final ChunkProgressListener QUIET = new ChunkProgressListener() {
        public void updateSpawnPos(ChunkPos pos) {}
        public void onStatusChange(ChunkPos pos, ChunkStatus status) {}
        public void start() {}
        public void stop() {}
    };
    public ForkLevel(MinecraftServer server, ServerLevel original, LevelStorageSource.LevelStorageAccess storage,
                     UUID branch, IsolationArea area, long epoch) {
        super(server, Util.backgroundExecutor(), storage,
                new DerivedLevelData(server.getWorldData(), (ServerLevelData) original.getLevelData()),
                original.dimension(), new LevelStem(original.dimensionTypeRegistration(), copyGenerator(original)),
                QUIET, original.isDebug(), original.getSeed(), List.of(), false, null);
        this.storage = storage;
        this.branch = branch;
        this.area = area;
        this.epoch = epoch;
        getWorldBorder().applySettings(original.getWorldBorder().createSettings());
        // No spawn ticket, no full-world copy. Normal player/ticket-driven loading remains.
    }
    private static ChunkGenerator copyGenerator(ServerLevel original) {
        var ops = RegistryOps.create(JsonOps.INSTANCE, original.registryAccess());
        var encoded = ChunkGenerator.CODEC.encodeStart(ops, original.getChunkSource().getGenerator())
                .getOrThrow(false, error -> { throw new IllegalStateException(error); });
        return ChunkGenerator.CODEC.parse(ops, encoded).getOrThrow(false, error -> { throw new IllegalStateException(error); });
    }
    @Override public void close() throws IOException {
        if (closed) return;
        closed = true;
        ((IsolationAccess.PoiCache) getPoiManager()).isolation$retire();
        try { super.close(); } finally { storage.close(); }
    }
    @Override public String toString() { return "Wonderland fork " + branch; }
}
