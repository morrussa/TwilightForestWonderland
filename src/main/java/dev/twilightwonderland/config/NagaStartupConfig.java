package dev.twilightwonderland.config;

import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;

/** Forge loads mod configs too late to choose mixins. Read the instance-wide setting once at startup. */
public final class NagaStartupConfig {
    private static final String FILE_NAME = "twilight_wonderland-naga.properties";
    private static final String DEFAULT_CONFIG = """
            # Twilight Wonderland Naga overhaul: true replaces Twilight Forest's Naga in every dimension.
            # false leaves the original Twilight Forest Naga in place everywhere.
            # Fully restart Minecraft or the dedicated server after editing this file.
            # Multiplayer clients and their server must use the same value.
            # Choose the mode before starting a new world; existing encounters are not converted.
            enabled=true
            """;

    private NagaStartupConfig() {}

    private static final class Startup {
        // Forge initializes CONFIGDIR before ModLauncher loads the Mixin config plugin.
        private static final boolean ENABLED = load(FMLPaths.CONFIGDIR.get().resolve(FILE_NAME));
    }

    public static boolean enabled() {
        return Startup.ENABLED;
    }

    static boolean load(Path file) {
        try {
            try {
                Files.writeString(file, DEFAULT_CONFIG, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            } catch (FileAlreadyExistsException ignored) {
                // The user's setting is never overwritten.
            }
            Properties properties = new Properties();
            try (var reader = Files.newBufferedReader(file)) {
                properties.load(reader);
            }
            String value = properties.getProperty("enabled", "true").trim();
            if ("true".equalsIgnoreCase(value)) return true;
            if ("false".equalsIgnoreCase(value)) return false;
            throw new IllegalArgumentException("Expected enabled=true or enabled=false");
        } catch (IOException | IllegalArgumentException exception) {
            // Do not silently select a different boss when an explicit setting cannot be read.
            throw new IllegalStateException("Invalid Naga startup config " + file + "; expected enabled=true or enabled=false", exception);
        }
    }
}
