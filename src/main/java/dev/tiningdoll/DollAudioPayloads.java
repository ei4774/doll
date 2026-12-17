package dev.tiningdoll;

import io.netty.buffer.ByteBuf;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.minecraft.Util;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

public final class DollAudioPayloads {
    public static final int MAX_AUDIO_BYTES = 64 * 1024 * 1024;
    public static final int MAX_CATALOG_FILES = 128;
    private static final int CHUNK_BYTES = 24 * 1024;
    private static final double MAX_REQUEST_DISTANCE_SQUARED = 64.0D * 64.0D;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<Path, DigestEntry> DIGESTS = new ConcurrentHashMap<>();
    private static final java.util.Set<java.util.UUID> ACTIVE_REQUESTS = ConcurrentHashMap.newKeySet();

    private static final CustomPacketPayload.Type<AudioRequest> REQUEST_TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(DollMod.MOD_ID, "audio_request"));
    private static final CustomPacketPayload.Type<AudioChunk> CHUNK_TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(DollMod.MOD_ID, "audio_chunk"));
    private static final StreamCodec<ByteBuf, byte[]> LIMITED_BYTES = new StreamCodec<>() {
        @Override
        public byte[] decode(ByteBuf buffer) {
            return FriendlyByteBuf.readByteArray(buffer, CHUNK_BYTES);
        }

        @Override
        public void encode(ByteBuf buffer, byte[] data) {
            if (data.length > CHUNK_BYTES) throw new IllegalArgumentException("Audio chunk exceeds limit");
            FriendlyByteBuf.writeByteArray(buffer, data);
        }
    };
    private static final StreamCodec<RegistryFriendlyByteBuf, AudioRequest> REQUEST_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, AudioRequest::pos,
            ByteBufCodecs.STRING_UTF8, AudioRequest::sha256,
            ByteBufCodecs.VAR_INT, AudioRequest::offset,
            AudioRequest::new);
    private static final StreamCodec<RegistryFriendlyByteBuf, AudioChunk> CHUNK_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, AudioChunk::pos,
            ByteBufCodecs.STRING_UTF8, AudioChunk::sha256,
            ByteBufCodecs.VAR_INT, AudioChunk::totalBytes,
            ByteBufCodecs.VAR_INT, AudioChunk::offset,
            ByteBufCodecs.STRING_UTF8, AudioChunk::extension,
            LIMITED_BYTES, AudioChunk::data,
            AudioChunk::new);

    private DollAudioPayloads() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1")
                .playToServer(REQUEST_TYPE, REQUEST_CODEC, DollAudioPayloads::handleRequest)
                .playToClient(CHUNK_TYPE, CHUNK_CODEC, DollAudioPayloads::handleChunk);
    }

    public static AudioSelection chooseAudio(Path directory, BlockPos pos, long startTick) {
        try {
            Files.createDirectories(directory);
            List<Path> files;
            try (var stream = Files.list(directory)) {
                files = stream.filter(DollAudioPayloads::isSafeAudioFile)
                        .sorted(java.util.Comparator.comparing(file -> file.getFileName().toString()))
                        .toList();
            }
            if (files.isEmpty()) return null;
            int index = net.minecraft.util.RandomSource.create(pos.asLong() ^ startTick).nextInt(files.size());
            Path selected = files.get(index).toRealPath();
            return new AudioSelection(selected.getFileName().toString(), sha256(selected), files.size() == 1);
        } catch (IOException | RuntimeException failure) {
            LOGGER.warn("Could not select Doll audio from {}", directory, failure);
            return null;
        }
    }

    public static List<String> listAudio(Path directory) {
        try {
            Files.createDirectories(directory);
            try (var files = Files.list(directory)) {
                var candidates = files.filter(DollAudioPayloads::isSafeAudioFile)
                        .map(path -> path.getFileName().toString()).filter(DollAudioPayloads::isSafeAudioName)
                        .sorted().limit(MAX_CATALOG_FILES).toList();
                java.util.ArrayList<String> names = new java.util.ArrayList<>();
                int bytes = 0;
                for (String candidate : candidates) {
                    bytes += candidate.getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 3;
                    if (bytes > 24_000) break;
                    names.add(candidate);
                }
                return List.copyOf(names);
            }
        } catch (IOException failure) {
            LOGGER.warn("Could not list Doll audio files in {}", directory, failure);
            return List.of();
        }
    }

    public static boolean isSafeAudioName(String name) {
        return name != null && !name.isEmpty() && name.length() <= 255 && !name.equals(".") && !name.equals("..")
                && !name.contains("/") && !name.contains("\\") && !name.contains(":") && name.indexOf('\0') < 0;
    }

    public static AudioSelection selectAudio(Path directory, String fileName) {
        if (!isSafeAudioName(fileName)) return null;
        try {
            Path root = directory.toRealPath();
            Path candidate = root.resolve(fileName);
            if (!isSafeAudioFile(candidate)) return null;
            Path selected = candidate.toRealPath();
            if (!root.equals(selected.getParent())) return null;
            return new AudioSelection(fileName, sha256(selected), true);
        } catch (IOException | RuntimeException failure) {
            LOGGER.debug("Could not select Doll audio file {}", fileName, failure);
            return null;
        }
    }

    public static void requestFromServer(BlockPos pos, String sha256, int offset) {
        PacketDistributor.sendToServer(new AudioRequest(pos, sha256, offset));
    }

    private static void handleRequest(AudioRequest request, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)
                || !isValidHash(request.sha256()) || request.offset() < 0 || request.offset() > MAX_AUDIO_BYTES) return;
        ServerLevel level = player.serverLevel();
        if (!isAuthorized(player, level, request.pos(), request.sha256())) return;
        java.util.UUID playerId = player.getUUID();
        if (!ACTIVE_REQUESTS.add(playerId)) return;

        String fileName = authorizedFile(level, request.pos(), request.sha256());
        if (fileName == null) {
            ACTIVE_REQUESTS.remove(playerId);
            return;
        }
        var server = player.getServer();
        Util.nonCriticalIoPool().execute(() -> {
            AudioChunk chunk;
            try {
                chunk = readChunk(FMLPaths.CONFIGDIR.get(), request.pos(), fileName, request.sha256(), request.offset());
            } catch (IOException | RuntimeException failure) {
                LOGGER.debug("Doll audio chunk request rejected for {}", fileName, failure);
                chunk = AudioChunk.failure(request.pos(), request.sha256());
            }
            AudioChunk response = chunk;
            if (server != null) server.execute(() -> {
                ACTIVE_REQUESTS.remove(playerId);
                ServerPlayer current = server.getPlayerList().getPlayer(playerId);
                if (current != null && current.serverLevel() == level
                        && isAuthorized(current, level, request.pos(), request.sha256())) {
                    PacketDistributor.sendToPlayer(current, response);
                }
            });
        });
    }

    private static void handleChunk(AudioChunk chunk, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!isValidHash(chunk.sha256())) return;
            if (net.neoforged.fml.loading.FMLEnvironment.dist == net.neoforged.api.distmarker.Dist.CLIENT) {
                dev.tiningdoll.client.DollAudioClientCache.accept(chunk);
            }
        });
    }

    private static boolean isAuthorized(ServerPlayer player, ServerLevel level, BlockPos pos, String hash) {
        if (player.serverLevel() != level || player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D,
                pos.getZ() + 0.5D) > MAX_REQUEST_DISTANCE_SQUARED || !level.hasChunkAt(pos)) return false;
        return authorizedFile(level, pos, hash) != null;
    }

    private static String authorizedFile(ServerLevel level, BlockPos pos, String hash) {
        if (level.getBlockEntity(pos) instanceof DollBlockEntity doll
                && level.getBlockState(pos).getValue(DollBlock.POWERED)
                && hash.equals(doll.audioSha256()) && !doll.audioFileName().isBlank()) return doll.audioFileName();
        if (level.getBlockEntity(pos) instanceof DollVisualizerBlockEntity visualizer
                && visualizer.playing() && hash.equals(visualizer.audioSha256())
                && !visualizer.selectedFile().isBlank()) return visualizer.selectedFile();
        return null;
    }

    public static AudioChunk readChunk(Path configDirectory, BlockPos pos, String fileName, String hash, int offset)
            throws IOException {
        Path audioRoot = DollConfigFiles.audio(configDirectory).toRealPath();
        if (fileName.isBlank() || fileName.contains("/") || fileName.contains("\\")) {
            throw new IOException("Invalid audio file name");
        }
        Path candidate = audioRoot.resolve(fileName);
        if (!Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS) || !isSupported(candidate)) {
            throw new IOException("Audio file is unavailable");
        }
        Path realPath = candidate.toRealPath();
        if (!realPath.getParent().equals(audioRoot)) throw new IOException("Audio path escaped its directory");
        long size = Files.size(realPath);
        if (size <= 0 || size > MAX_AUDIO_BYTES || offset < 0 || offset > size) throw new IOException("Audio size or offset invalid");
        String currentHash = sha256(realPath);
        if (!currentHash.equals(hash)) throw new IOException("Audio changed after selection");
        FileTime modified = Files.getLastModifiedTime(realPath, LinkOption.NOFOLLOW_LINKS);
        int length = (int)Math.min(CHUNK_BYTES, size - offset);
        byte[] data = new byte[length];
        try (FileChannel channel = FileChannel.open(realPath, StandardOpenOption.READ)) {
            channel.position(offset);
            java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(data);
            while (buffer.hasRemaining()) {
                if (channel.read(buffer) < 0) throw new IOException("Audio changed during transfer");
            }
        }
        if (Files.size(realPath) != size
                || !Files.getLastModifiedTime(realPath, LinkOption.NOFOLLOW_LINKS).equals(modified)) {
            throw new IOException("Audio changed during transfer");
        }
        return new AudioChunk(pos, hash, (int)size, offset, extension(realPath), data);
    }

    private static boolean isSafeAudioFile(Path file) {
        try {
            return Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                    && Files.size(file) > 0 && Files.size(file) <= MAX_AUDIO_BYTES && isSupported(file);
        } catch (IOException unavailable) {
            return false;
        }
    }

    private static String sha256(Path file) throws IOException {
        long size = Files.size(file);
        FileTime modified = Files.getLastModifiedTime(file, LinkOption.NOFOLLOW_LINKS);
        DigestEntry cached = DIGESTS.get(file);
        if (cached != null && cached.size() == size && cached.modified().equals(modified)) return cached.hash();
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
        if (Files.size(file) != size || !Files.getLastModifiedTime(file, LinkOption.NOFOLLOW_LINKS).equals(modified)) {
            throw new IOException("Audio changed while hashing");
        }
        String hash = HexFormat.of().formatHex(digest.digest());
        DIGESTS.put(file, new DigestEntry(size, modified, hash));
        return hash;
    }

    private static boolean isSupported(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".ogg") || name.endsWith(".wav") || name.endsWith(".mp3")
                || name.endsWith(".m4a") || name.endsWith(".aiff") || name.endsWith(".aif") || name.endsWith(".au");
    }

    private static String extension(Path file) throws IOException {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        if (dot < 0) throw new IOException("Audio file has no extension");
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean isValidHash(String hash) {
        return hash != null && hash.matches("[0-9a-f]{64}");
    }

    public record AudioSelection(String fileName, String sha256, boolean looping) {
    }

    private record DigestEntry(long size, FileTime modified, String hash) {
    }

    public record AudioRequest(BlockPos pos, String sha256, int offset) implements CustomPacketPayload {
        @Override
        public Type<? extends CustomPacketPayload> type() {
            return REQUEST_TYPE;
        }
    }

    public record AudioChunk(BlockPos pos, String sha256, int totalBytes, int offset,
            String extension, byte[] data) implements CustomPacketPayload {
        static AudioChunk failure(BlockPos pos, String sha256) {
            return new AudioChunk(pos, sha256, -1, 0, "", new byte[0]);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return CHUNK_TYPE;
        }
    }
}
