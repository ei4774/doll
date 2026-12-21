package dev.tiningdoll;

import java.nio.file.Path;
import java.util.Locale;

public final class DollAudioFormats {
    private DollAudioFormats() {
    }

    public static boolean isSupported(Path path) {
        return path != null && isSupportedName(path.getFileName().toString());
    }

    public static boolean isSupportedName(String name) {
        if (name == null) return false;
        int dot = name.lastIndexOf('.');
        return dot >= 0 && isSupportedExtension(name.substring(dot + 1));
    }

    public static boolean isSupportedExtension(String extension) {
        if (extension == null) return false;
        return switch (extension.toLowerCase(Locale.ROOT)) {
            case "ogg", "wav", "mp3", "m4a", "aiff", "aif", "au" -> true;
            default -> false;
        };
    }

    public static boolean isSha256(String value) {
        if (value == null || value.length() != 64) return false;
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if ((character < '0' || character > '9')
                    && (character < 'a' || character > 'f')) return false;
        }
        return true;
    }
}
