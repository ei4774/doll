package dev.tiningdoll.client;

import dev.tiningdoll.DollAudioFormats;
import dev.tiningdoll.DollConfigFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.neoforged.fml.loading.FMLPaths;

public final class DollAudioFiles {
    private DollAudioFiles() {
    }

    public static List<Path> list() {
        Path directory = DollConfigFiles.audio(FMLPaths.CONFIGDIR.get());
        try (var files = Files.list(directory)) {
            return files.filter(Files::isRegularFile)
                    .filter(DollAudioFormats::isSupported)
                    .sorted()
                    .toList();
        } catch (IOException unavailable) {
            return List.of();
        }
    }
}
