package dev.twilightwonderland.isolation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class RetiredBranchCleanupTest {
    @TempDir Path temp;
    @Test void queuedCleanupOnlyTouchesTheNamedClosedBranch() throws Exception {
        UUID retired = UUID.randomUUID(), retained = UUID.randomUUID();
        Files.createDirectories(temp.resolve(retired.toString()).resolve("region"));
        Files.writeString(temp.resolve(retired.toString()).resolve("region/r.0.0.mca"), "fixture");
        Files.createDirectories(temp.resolve(retained.toString()));
        Path survivor = temp.resolve(retained.toString()).resolve("marker");
        Files.writeString(survivor, "keep");
        try (var cleanup = new RetiredBranchCleanup(temp)) {
            cleanup.enqueue(retired); cleanup.enqueue(retired); cleanup.await();
            assertFalse(Files.exists(temp.resolve(retired.toString())));
            assertEquals("keep", Files.readString(survivor));
        }
    }
}
