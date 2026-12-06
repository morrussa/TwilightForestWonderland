package dev.twilightwonderland.isolation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class IsolationIndexTest {
    @TempDir Path temp;
    @Test void historicalRegionsStayOutOfWorkQueueAndOwnersRetire() throws Exception {
        var directory = new IsolationDirectory(temp.resolve("index.dat"));
        for (int i = 0; i < 5000; i++) directory.region(new IsolationArea(i, 0));
        var region = directory.region(new IsolationArea(1, 1));
        UUID id = UUID.randomUUID(); region.branches.put(id, false); directory.save(region);
        assertEquals(1, directory.workRegions().size());
        assertSame(region, directory.owning(id).orElseThrow());
        region.resetComplete(); directory.save(region);
        assertTrue(directory.workRegions().isEmpty());
        assertTrue(directory.owning(id).isEmpty());
    }
    @Test void negativeCellBoundariesAndSceneIdentityDoNotLoseNeighbors() {
        var index = new IsolationSpatialIndex<String>();
        Object scene = new Object(), other = new Object();
        index.add(scene, -1, -1, "west");
        index.add(scene, 95, 0, "east");
        index.add(other, 0, 0, "other");
        for (int i = 0; i < 5000; i++) index.add(scene, 10000 + i * 96, 0, "distant");
        assertEquals(java.util.Set.of("west", "east"), new java.util.HashSet<>(index.nearby(scene, 0, 0)));
    }
}
