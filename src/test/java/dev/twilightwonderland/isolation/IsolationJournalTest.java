package dev.twilightwonderland.isolation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class IsolationJournalTest {
    @TempDir Path temp;
    @Test void wonderlandReplaysOnlyItsOwnDimensionJournal() throws Exception {
        var area = new IsolationArea(3, 4);
        Path legacyIndex = temp.resolve("twilight_wonderland/isolation/index.dat");
        Path legacyJournal = legacyIndex.resolveSibling("index.dat.journal");
        var legacy = new IsolationDirectory(legacyIndex);
        var legacyRegion = legacy.region(area);
        legacyRegion.resetPending = true;
        legacyRegion.resetting = true;
        legacyRegion.retainedBranch = UUID.randomUUID();
        legacy.save(legacyRegion);
        // A replay of this synthetic legacy journal would rewrite its torn ending.
        Files.write(legacyJournal, new byte[]{0}, StandardOpenOption.APPEND);
        byte[] legacyBytes = Files.readAllBytes(legacyJournal);

        Path index = IsolationDirectory.indexIn(temp.resolve("dimensions/twilight_wonderland/wonderland"));
        assertEquals(temp.resolve("dimensions/twilight_wonderland/wonderland/isolation/index.dat"), index);
        assertFalse(IsolationDirectory.hasHistory(index));
        var wonderland = new IsolationDirectory(index);
        assertTrue(wonderland.regions().isEmpty());
        var region = wonderland.region(area);
        region.resetPending = true;
        region.resetting = true;
        region.retainedBranch = UUID.randomUUID();
        wonderland.save(region);

        assertFalse(Files.exists(index));
        assertTrue(IsolationDirectory.hasHistory(index), "A Wonderland journal alone must trigger startup recovery");
        var restored = new IsolationDirectory(index);
        assertTrue(restored.region(area).resetting && restored.region(area).resetPending);
        assertEquals(region.retainedBranch, restored.region(area).retainedBranch);
        assertTrue(restored.owning(legacyRegion.retainedBranch).isEmpty());
        assertArrayEquals(legacyBytes, Files.readAllBytes(legacyJournal));
    }
    @Test void incrementalRecoveryIncludesResetIntentWithoutSnapshot() throws Exception {
        Path path = temp.resolve("index.dat");
        var directory = new IsolationDirectory(path);
        var region = directory.region(new IsolationArea(3, 4));
        region.retainedBranch = UUID.randomUUID();
        region.resetPending = true; region.resetting = true;
        region.retiredEncounters.add(UUID.randomUUID());
        directory.save(region);
        assertFalse(Files.exists(path));
        var restored = new IsolationDirectory(path).region(region.area);
        assertTrue(restored.resetting && restored.resetPending);
        assertEquals(region.retainedBranch, restored.retainedBranch);
        assertEquals(region.retiredEncounters, restored.retiredEncounters);
    }
    @Test void partialAppendIsTrimmedAndFutureUpdatesRemainReadable() throws Exception {
        Path path = temp.resolve("index.dat"), journal = temp.resolve("index.dat.journal");
        var directory = new IsolationDirectory(path);
        var region = directory.region(new IsolationArea(0, 0));
        region.epoch = 4; directory.save(region);
        long valid = Files.size(journal);
        Files.write(journal, new byte[]{0, 0, 0, 50, 1, 2, 3, 4, 5}, StandardOpenOption.APPEND);
        var restored = new IsolationDirectory(path);
        assertEquals(valid, Files.size(journal));
        assertEquals(4, restored.region(region.area).epoch);
        restored.region(region.area).epoch = 5; restored.save(restored.region(region.area));
        assertEquals(5, new IsolationDirectory(path).region(region.area).epoch);
    }
    @Test void oldJournalCannotRollBackANewerSnapshot() throws Exception {
        Path path = temp.resolve("index.dat"), journal = temp.resolve("index.dat.journal");
        var directory = new IsolationDirectory(path);
        var region = directory.region(new IsolationArea(0, 0));
        region.epoch = 4; directory.save(region);
        byte[] stale = Files.readAllBytes(journal);
        region.epoch = 5; directory.save();
        Files.write(journal, stale);
        assertEquals(5, new IsolationDirectory(path).region(region.area).epoch);
    }
    @Test void appendSizeDoesNotDependOnHistoricalRegionCount() throws Exception {
        var directory = new IsolationDirectory(temp.resolve("index.dat"));
        for (int i = 0; i < 5000; i++) directory.region(new IsolationArea(i, 0)).retainedBroken = true;
        directory.save();
        directory.save(directory.region(new IsolationArea(42, 0)));
        assertTrue(Files.size(temp.resolve("index.dat.journal")) < 1024);
    }
    @Test void completeChecksumCorruptionStopsRecovery() throws Exception {
        Path path = temp.resolve("index.dat"), journal = temp.resolve("index.dat.journal");
        var directory = new IsolationDirectory(path);
        directory.save(directory.region(new IsolationArea(0, 0)));
        byte[] frame = Files.readAllBytes(journal); frame[frame.length - 2] ^= 1; Files.write(journal, frame);
        assertThrows(java.io.IOException.class, () -> new IsolationDirectory(path));
    }
}
