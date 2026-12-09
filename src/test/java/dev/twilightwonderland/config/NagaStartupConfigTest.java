package dev.twilightwonderland.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class NagaStartupConfigTest {
    @TempDir Path directory;

    @Test void missingConfigDefaultsToOverhaul() throws IOException {
        Path file = directory.resolve("twilight_wonderland-naga.properties");
        assertTrue(NagaStartupConfig.load(file));
        assertTrue(Files.readAllLines(file).contains("enabled=true"));
    }

    @Test void explicitOptOutIsPreserved() throws IOException {
        Path file = directory.resolve("twilight_wonderland-naga.properties");
        Files.writeString(file, "enabled=false\n");
        assertFalse(NagaStartupConfig.load(file));
        assertEquals("enabled=false\n", Files.readString(file));
    }

    @Test void invalidModeIsNotSilentlyAccepted() throws IOException {
        Path file = directory.resolve("twilight_wonderland-naga.properties");
        Files.writeString(file, "enabled=maybe\n");
        assertThrows(IllegalStateException.class, () -> NagaStartupConfig.load(file));
    }
}
