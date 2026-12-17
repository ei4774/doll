package dev.tiningdoll.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.client.sounds.LoopingAudioStream;

public final class DollAudioStreams {
    private record DurationCache(long size, long modified, double seconds) {
    }

    private static final Map<Path, DurationCache> DURATIONS = new ConcurrentHashMap<>();

    private DollAudioStreams() {
    }

    public static AudioStream open(Path file, boolean looping) throws IOException {
        return open(file, looping, 0.0D);
    }

    public static AudioStream open(Path file, boolean looping, double offsetSeconds) throws IOException {
        AudioStream stream = openRaw(file, looping);
        if (!Double.isFinite(offsetSeconds) || offsetSeconds <= 0.0D) return stream;
        try {
            double offset = offsetSeconds;
            if (looping) {
                double duration = durationSeconds(file);
                if (duration > 0.0D) offset %= duration;
            }
            return skip(stream, offset);
        } catch (IOException | RuntimeException failure) {
            stream.close();
            throw failure;
        }
    }

    public static AudioStream skip(AudioStream stream, double offsetSeconds) {
        if (!Double.isFinite(offsetSeconds) || offsetSeconds <= 0.0D) return stream;
        return new OffsetAudioStream(stream, offsetSeconds);
    }

    public static double durationSeconds(Path file) throws IOException {
        Path key = file.toAbsolutePath().normalize();
        long size = Files.size(key);
        long modified = Files.getLastModifiedTime(key).toMillis();
        DurationCache cached = DURATIONS.get(key);
        if (cached != null && cached.size() == size && cached.modified() == modified) return cached.seconds();

        long frames = 0L;
        try (AudioStream stream = openRaw(key, false)) {
            int frameSize = stream.getFormat().getFrameSize();
            if (frameSize <= 0 || stream.getFormat().getSampleRate() <= 0.0F) {
                throw new IOException("Invalid audio stream format: " + key);
            }
            while (true) {
                var pcm = stream.read(65_536);
                int decodedFrames = pcm.remaining() / frameSize;
                if (decodedFrames == 0) break;
                frames += decodedFrames;
            }
            double seconds = frames / (double)stream.getFormat().getSampleRate();
            if (seconds <= 0.0D) throw new IOException("Audio file contains no decoded frames: " + key);
            DURATIONS.put(key, new DurationCache(size, modified, seconds));
            return seconds;
        }
    }

    private static AudioStream openRaw(Path file, boolean looping) throws IOException {
        byte[] header;
        try (var input = Files.newInputStream(file)) {
            header = input.readNBytes(12);
        }
        if (header.length >= 8 && header[4] == 'f' && header[5] == 't'
                && header[6] == 'y' && header[7] == 'p') {
            return new M4aAudioStream(file, looping);
        }
        if (header.length >= 4 && header[0] == 'O' && header[1] == 'g'
                && header[2] == 'g' && header[3] == 'S') {
            var input = Files.newInputStream(file);
            try {
                return looping ? new LoopingAudioStream(JOrbisAudioStream::new, input)
                        : new JOrbisAudioStream(input);
            } catch (IOException | RuntimeException failure) {
                input.close();
                throw failure;
            }
        }
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".mp3")) return new Mp3AudioStream(file, looping);
        if (name.endsWith(".m4a")) throw new IOException("M4A file is not an MP4/AAC container: " + file);
        return new PcmFileAudioStream(file, looping);
    }
}
