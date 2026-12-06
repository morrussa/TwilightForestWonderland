package dev.twilightwonderland.isolation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class IsolationDirectoryTest {
    @TempDir Path path;
    @Test void sequentialVisitorsDoNotConflictButDistinctBrokenBranchesDo() throws Exception {
        var directory = new IsolationDirectory(path.resolve("index.dat"));
        var region = directory.region(new IsolationArea(0, 0));
        region.broken(null);
        region.broken(null);
        assertFalse(region.resetPending);
        UUID clean = UUID.randomUUID(), broken = UUID.randomUUID();
        region.branches.put(clean, false);
        region.branches.put(broken, false);
        assertFalse(region.resetPending);
        region.broken(broken);
        assertTrue(region.resetPending);
        directory.save();
        var restored = new IsolationDirectory(path.resolve("index.dat")).region(region.area);
        assertTrue(restored.retainedBroken && restored.resetPending);
        assertFalse(restored.branches.get(clean));
        assertTrue(restored.branches.get(broken));
        restored.resetComplete();
        assertEquals(1, restored.epoch);
        assertFalse(restored.resetPending || restored.retainedBroken);
        assertTrue(restored.branches.isEmpty());
    }
    @Test void twoNewHistoriesCanConflictWithoutAnotherBreakInTheOriginal() throws Exception {
        var region = new IsolationDirectory(path.resolve("index.dat")).region(new IsolationArea(-2, 4));
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        region.branches.put(first, false);
        region.branches.put(second, false);
        region.broken(first);
        assertFalse(region.resetPending);
        region.broken(second);
        assertTrue(region.resetPending);
    }
    @Test void cellBoundariesUseFloorDivisionOnBothSidesOfZero() {
        assertEquals(new IsolationArea(0, 0), IsolationArea.atChunk(-16, 15));
        assertEquals(new IsolationArea(-1, 1), IsolationArea.atChunk(-17, 16));
        assertTrue(new IsolationArea(-1, 1).contains(-48, 16));
        assertFalse(new IsolationArea(-1, 1).contains(-16, 16));
    }
    @Test void soleEditedForkBecomesTheHistoryForTheNextVisitor() throws Exception {
        var directory = new IsolationDirectory(path.resolve("index.dat"));
        var region = directory.region(new IsolationArea(5, -3));
        UUID changed = UUID.randomUUID(), clean = UUID.randomUUID();
        region.branches.put(changed, false);
        region.branches.put(clean, false);
        region.broken(changed);
        assertFalse(region.resetPending);
        assertEquals(java.util.Set.of(clean), region.settle());
        assertEquals(changed, region.retainedBranch);
        assertTrue(region.retainedBroken);
        region.broken(changed);
        assertFalse(region.resetPending);
        directory.save();
        var restored = new IsolationDirectory(path.resolve("index.dat"));
        assertEquals(changed, restored.region(region.area).retainedBranch);
        assertTrue(restored.owning(changed).isPresent());
    }
}
