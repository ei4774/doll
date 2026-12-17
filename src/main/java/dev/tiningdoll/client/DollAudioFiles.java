package dev.tiningdoll.client;

import dev.tiningdoll.DollConfigFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import net.neoforged.fml.loading.FMLPaths;

public final class DollAudioFiles {
    private DollAudioFiles() {
    }

    public static List<Path> list() {
        Path directory = DollConfigFiles.audio(FMLPaths.CONFIGDIR.get());
        try (var files = Files.list(directory)) {
            return files.filter(Files::isRegularFile)
                    .filter(DollAudioFiles::isSupported)
                    .sorted()
                    .toList();
        } catch (IOException unavailable) {
            return List.of();
        }
    }

    static boolean isSupported(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".ogg") || name.endsWith(".wav") || name.endsWith(".mp3")
                || name.endsWith(".m4a") || name.endsWith(".aiff") || name.endsWith(".aif") || name.endsWith(".au");
    }
}
