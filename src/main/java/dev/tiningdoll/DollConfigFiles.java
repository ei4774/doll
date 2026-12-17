package dev.tiningdoll;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class DollConfigFiles {
    private DollConfigFiles() {
    }

    public static Path root(Path configDirectory) {
        return configDirectory.resolve(DollMod.MOD_ID);
    }

    public static Path skins(Path configDirectory) {
        return root(configDirectory).resolve("skins");
    }

    public static Path audio(Path configDirectory) {
        return root(configDirectory).resolve("audio");
    }

    public static void createDirectories(Path configDirectory) throws IOException {
        Files.createDirectories(skins(configDirectory));
        Files.createDirectories(audio(configDirectory));
    }
}
