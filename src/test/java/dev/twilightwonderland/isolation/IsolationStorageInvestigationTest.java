package dev.twilightwonderland.isolation;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.IOWorker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Readiness investigation against the real Minecraft storage implementation.
 * Uses tiny synthetic NBT records in JUnit temporary directories, never world saves.
 * These tests characterize raw storage; they do not implement safe live chunk reset.
 */
class IsolationStorageInvestigationTest {
    @TempDir Path directory;

    private static final class Worker extends IOWorker {
        Worker(Path path) { super(path, true, "wonderland-isolation-investigation"); }
    }

    private static CompoundTag record(String marker) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Marker", marker);
        return tag;
    }

    @Test void singleEntryRemovalPreservesNeighborsAndSurvivesReopen() throws IOException {
        ChunkPos target = new ChunkPos(0, 0);
        ChunkPos neighbor = new ChunkPos(1, 0);
        Path region = directory.resolve("region");
        try (Worker worker = new Worker(region)) {
            worker.store(target, record("target")).join();
            worker.store(neighbor, record("neighbor")).join();
            worker.store(target, null).join();
            worker.synchronize(true).join();
            assertTrue(worker.loadAsync(target).join().isEmpty());
            assertEquals("neighbor", worker.loadAsync(neighbor).join().orElseThrow().getString("Marker"));
        }
        try (Worker reopened = new Worker(region)) {
            assertTrue(reopened.loadAsync(target).join().isEmpty());
            assertEquals("neighbor", reopened.loadAsync(neighbor).join().orElseThrow().getString("Marker"));
        }
    }

    @Test void aLateOldSaveRecreatesAnAlreadyClearedEntry() throws IOException {
        ChunkPos pos = new ChunkPos(-1, -1);
        try (Worker worker = new Worker(directory.resolve("region"))) {
            worker.store(pos, record("old-history")).join();
            worker.store(pos, null).join();
            worker.synchronize(true).join();
            assertTrue(worker.loadAsync(pos).join().isEmpty());
            // Equivalent storage ordering to an old unload callback arriving after invalidation.
            worker.store(pos, record("old-history")).join();
            worker.synchronize(true).join();
            assertEquals("old-history", worker.loadAsync(pos).join().orElseThrow().getString("Marker"),
                    "Raw IOWorker has no history-generation check; a production backend must supply one.");
        }
    }

    @Test void terrainInvalidationDoesNotClearEntitiesOrPoi() throws IOException {
        ChunkPos pos = new ChunkPos(4, 7);
        try (Worker terrain = new Worker(directory.resolve("region"));
             Worker entities = new Worker(directory.resolve("entities"));
             Worker poi = new Worker(directory.resolve("poi"))) {
            terrain.store(pos, record("blocks")).join();
            entities.store(pos, record("entities")).join();
            poi.store(pos, record("poi")).join();
            terrain.store(pos, null).join();
            terrain.synchronize(true).join();
            assertTrue(terrain.loadAsync(pos).join().isEmpty());
            assertEquals("entities", entities.loadAsync(pos).join().orElseThrow().getString("Marker"));
            assertEquals("poi", poi.loadAsync(pos).join().orElseThrow().getString("Marker"));
            // Separate invalidations are required even when all stores refer to the same chunk.
            entities.store(pos, null).join();
            poi.store(pos, null).join();
            entities.synchronize(true).join();
            poi.synchronize(true).join();
            assertTrue(entities.loadAsync(pos).join().isEmpty());
            assertTrue(poi.loadAsync(pos).join().isEmpty());
        }
    }
}
