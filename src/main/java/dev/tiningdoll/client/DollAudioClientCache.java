package dev.tiningdoll.client;

import com.mojang.logging.LogUtils;
import dev.tiningdoll.DollAudioPayloads;
import dev.tiningdoll.DollAudioPayloads.AudioChunk;
import dev.tiningdoll.DollAudioRequestQueue;
import dev.tiningdoll.DollMusic;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.Util;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;

public final class DollAudioClientCache {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long REQUEST_RETRY_NANOS = TimeUnit.SECONDS.toNanos(3);
    private static final long FAILURE_RETRY_NANOS = TimeUnit.SECONDS.toNanos(20);
    private static final Path CACHE_DIRECTORY = FMLPaths.CONFIGDIR.get().resolve("doll").resolve("audio-cache");
    private static final Map<String, Path> CACHED = new HashMap<>();
    private static final DollAudioRequestQueue REQUESTS = new DollAudioRequestQueue(REQUEST_RETRY_NANOS);
    private static final Map<String, Long> FAILED_UNTIL = new HashMap<>();
    private static boolean indexed;

    private DollAudioClientCache() {
    }

    public static synchronized Path find(BlockPos pos, String sha256) {
        if (!isHash(sha256)) return null;
        indexCache();
        Path file = CACHED.get(sha256);
        return file != null && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) ? file : null;
    }

    public static synchronized void request(BlockPos pos, String sha256) {
        if (!isHash(sha256) || Minecraft.getInstance().getConnection() == null || find(pos, sha256) != null) return;
        long now = System.nanoTime();
        Long failedUntil = FAILED_UNTIL.get(sha256);
        if (failedUntil != null && now < failedUntil) return;
        if (failedUntil != null) FAILED_UNTIL.remove(sha256);

        if (!REQUESTS.canRequest(sha256, now)) return;
        try {
            Files.createDirectories(CACHE_DIRECTORY);
            Path partial = partialPath(sha256);
            long offset = Files.exists(partial) ? Files.size(partial) : 0L;
            if (offset < 0 || offset > DollAudioPayloads.MAX_AUDIO_BYTES) {
                Files.deleteIfExists(partial);
                offset = 0;
            }
            if (REQUESTS.begin(sha256, pos, (int)offset, now)) {
                DollAudioPayloads.requestFromServer(pos, sha256, (int)offset);
            }
        } catch (IOException | RuntimeException failure) {
            LOGGER.warn("Could not request synchronized Doll audio {}", sha256, failure);
            REQUESTS.finish(sha256);
        }
    }

    public static void accept(AudioChunk chunk) {
        if (!REQUESTS.accept(chunk.sha256(), chunk.pos(), chunk.totalBytes() > 0 ? chunk.offset() : -1)) return;
        if (chunk.totalBytes() <= 0) {
            fail(chunk.sha256(), true);
            return;
        }
        if (chunk.totalBytes() > DollAudioPayloads.MAX_AUDIO_BYTES || chunk.offset() < 0
                || (chunk.data().length == 0 && chunk.offset() != chunk.totalBytes())
                || chunk.data().length > 24 * 1024
                || chunk.offset() + (long)chunk.data().length > chunk.totalBytes()
                || !isExtension(chunk.extension())) {
            fail(chunk.sha256(), true);
            return;
        }
        Util.nonCriticalIoPool().execute(() -> appendChunk(chunk));
    }

    private static void appendChunk(AudioChunk chunk) {
        try {
            Files.createDirectories(CACHE_DIRECTORY);
            Path partial = partialPath(chunk.sha256());
            long existing = Files.exists(partial) ? Files.size(partial) : 0L;
            if (existing != chunk.offset()) throw new IOException("Audio chunk offset does not match cached data");
            try (FileChannel channel = FileChannel.open(partial, StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE, chunk.offset() == 0 ? StandardOpenOption.TRUNCATE_EXISTING
                            : StandardOpenOption.APPEND)) {
                ByteBuffer data = ByteBuffer.wrap(chunk.data());
                while (data.hasRemaining()) channel.write(data);
            }

            long received = Files.size(partial);
            if (received == chunk.totalBytes()) {
                String actualHash = sha256(partial);
                if (!actualHash.equals(chunk.sha256())) throw new IOException("Synchronized audio hash mismatch");
                Path ready = CACHE_DIRECTORY.resolve(chunk.sha256() + "." + chunk.extension().toLowerCase(Locale.ROOT));
                try {
                    Files.move(partial, ready, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(partial, ready, StandardCopyOption.REPLACE_EXISTING);
                }
                synchronized (DollAudioClientCache.class) {
                    CACHED.put(chunk.sha256(), ready);
                    REQUESTS.finish(chunk.sha256());
                    FAILED_UNTIL.remove(chunk.sha256());
                }
                Minecraft.getInstance().execute(() -> {
                    DollMusic.audioReady(chunk.pos());
                    DollVisualizerClient.audioReady(chunk.pos());
                });
            } else if (received < chunk.totalBytes()) {
                REQUESTS.finish(chunk.sha256());
                Minecraft.getInstance().execute(() -> request(chunk.pos(), chunk.sha256()));
            } else {
                throw new IOException("Synchronized audio exceeded its advertised size");
            }
        } catch (IOException | RuntimeException failure) {
            LOGGER.warn("Could not cache synchronized Doll audio {}", chunk.sha256(), failure);
            fail(chunk.sha256(), true);
        }
    }

    private static synchronized void fail(String sha256, boolean discardPartial) {
        REQUESTS.finish(sha256);
        FAILED_UNTIL.put(sha256, System.nanoTime() + FAILURE_RETRY_NANOS);
        if (discardPartial) {
            try {
                Files.deleteIfExists(partialPath(sha256));
            } catch (IOException failure) {
                LOGGER.debug("Could not remove incomplete Doll audio cache {}", sha256, failure);
            }
        }
    }

    private static synchronized void indexCache() {
        if (indexed) return;
        indexed = true;
        try {
            Files.createDirectories(CACHE_DIRECTORY);
            try (var files = Files.list(CACHE_DIRECTORY)) {
                files.filter(file -> Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
                        .forEach(file -> {
                            String name = file.getFileName().toString();
                            int dot = name.indexOf('.');
                            if (dot == 64) {
                                String hash = name.substring(0, dot);
                                String extension = name.substring(dot + 1);
                                if (isHash(hash) && isExtension(extension)) CACHED.putIfAbsent(hash, file);
                            }
                        });
            }
        } catch (IOException failure) {
            LOGGER.warn("Could not index synchronized Doll audio cache", failure);
        }
    }

    private static Path partialPath(String sha256) {
        return CACHE_DIRECTORY.resolve(sha256 + ".part");
    }

    private static String sha256(Path file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        try (var input = Files.newInputStream(file)) {
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = input.read(buffer)) >= 0) digest.update(buffer, 0, read);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static boolean isHash(String hash) {
        return hash != null && hash.matches("[0-9a-f]{64}");
    }

    private static boolean isExtension(String extension) {
        return extension != null && extension.matches("(?i)(ogg|wav|mp3|m4a|aiff|aif|au)");
    }
}
