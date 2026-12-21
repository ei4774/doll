package dev.tiningdoll;

import dev.tiningdoll.client.DollAudioClientCache;
import dev.tiningdoll.client.DollAudioSoundInstance;
import dev.tiningdoll.client.DollRecordSoundInstance;
import dev.tiningdoll.client.DollAudioStreams;
import dev.tiningdoll.client.DollVisualizerClient;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

@EventBusSubscriber(modid = DollMod.MOD_ID, value = Dist.CLIENT)
public final class DollMusic {
    private record Playback(SoundInstance sound, String key, boolean finished) {
    }

    private record Track(Path file, double duration) {
    }

    private record Selection(String key, Path file, double offset, boolean looping,
            SoundEvent record, net.minecraft.client.resources.sounds.Sound recordSound, boolean finished) {
    }

    private static final Map<DollBlockEntity, Playback> PLAYING = new IdentityHashMap<>();
    private static final Map<Path, CompletableFuture<Double>> DURATIONS = new java.util.HashMap<>();
    private static final List<DollBlockEntity> UPDATE_BUFFER = new ArrayList<>();
    private static int ticks;

    private DollMusic() {
    }

    static void update(DollBlockEntity doll) {
        if (!(doll.getLevel() instanceof ClientLevel level) || level != Minecraft.getInstance().level) return;
        if (DollVisualizerClient.controls(doll)) {
            stop(doll);
            PLAYING.put(doll, new Playback(null, "visualizer-controlled", false));
            return;
        }
        Playback previous = PLAYING.get(doll);
        if (!doll.getBlockState().getValue(DollBlock.POWERED)) {
            stop(doll);
            return;
        }
        var player = Minecraft.getInstance().player;
        var pos = doll.getBlockPos();
        if (player == null || player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > 64.0D * 64.0D) {
            stop(doll);
            return;
        }

        long startTick = doll.musicStartedAt() == Long.MIN_VALUE ? level.getGameTime() : doll.musicStartedAt();
        double elapsed = Math.max(0L, level.getGameTime() - startTick) / 20.0D;
        Selection selection = selection(doll, level, startTick, elapsed);
        if (selection == null) {
            stop(doll);
            PLAYING.put(doll, new Playback(null, "pending", false));
            return;
        }
        if (previous != null && previous.key().equals(selection.key())) {
            if (previous.finished()) return;
            if (previous.sound() != null && Minecraft.getInstance().getSoundManager().isActive(previous.sound())) return;
        }
        if (selection.finished()) {
            stop(doll);
            PLAYING.put(doll, new Playback(null, selection.key(), true));
            return;
        }
        stop(doll);
        if (!canPlayAtCurrentVolume(SoundSource.RECORDS)) {
            PLAYING.put(doll, new Playback(null, selection.key(), false));
            return;
        }

        SoundInstance sound;
        if (selection.record() != null) {
            sound = new DollRecordSoundInstance(selection.record(), selection.recordSound(),
                    doll.getBlockPos(), selection.offset());
        } else {
            sound = new DollAudioSoundInstance(selection.file(), selection.looping(), doll.getBlockPos(), selection.offset());
        }
        PLAYING.put(doll, new Playback(sound, selection.key(), false));
        Minecraft.getInstance().getSoundManager().play(sound);
    }

    private static Selection selection(DollBlockEntity doll, ClientLevel level, long startTick, double elapsed) {
        Optional<Holder<JukeboxSong>> song = JukeboxSong.fromStack(level.registryAccess(), doll.getDisplayedItem());
        if (song.isPresent()) {
            JukeboxSong jukeboxSong = song.get().value();
            var events = Minecraft.getInstance().getSoundManager()
                    .getSoundEvent(jukeboxSong.soundEvent().value().getLocation());
            if (events == null) return new Selection("record-missing:" + startTick, null, 0, false,
                    null, null, true);
            Sound original = events.getSound(RandomSource.create(doll.getBlockPos().asLong() ^ startTick));
            Sound sound = new Sound(original.getLocation(), original.getVolume(), original.getPitch(),
                    original.getWeight(), original.getType(), true, original.shouldPreload(), 64);
            String key = "record:" + jukeboxSong.soundEvent().value().getLocation() + ":" + startTick;
            if (elapsed >= jukeboxSong.lengthInSeconds()) {
                return new Selection(key, null, 0, false, null, null, true);
            }
            return new Selection(key, null, elapsed, false,
                    jukeboxSong.soundEvent().value(), sound, false);
        }

        String fileName = doll.audioFileName();
        String hash = doll.audioSha256();
        if (fileName.isBlank() || hash.isBlank()) return null;
        Path file = DollAudioClientCache.find(hash);
        if (file == null) {
            DollAudioClientCache.request(doll.getBlockPos(), hash);
            return null;
        }

        CompletableFuture<Double> duration = DURATIONS.computeIfAbsent(file,
                path -> CompletableFuture.supplyAsync(() -> {
                    try {
                        return DollAudioStreams.durationSeconds(path);
                    } catch (Exception failure) {
                        return 0.0D;
                    }
                }, net.minecraft.Util.nonCriticalIoPool()));
        if (!duration.isDone()) return null;
        double seconds = duration.getNow(0.0D);
        if (!Double.isFinite(seconds) || seconds <= 0.0D) {
            return new Selection("audio-invalid:" + hash, null, 0, false, null, null, true);
        }
        String key = "audio:" + hash + ":" + startTick;
        if (!doll.audioLooping() && elapsed >= seconds) {
            return new Selection(key, null, 0, false, null, null, true);
        }
        return new Selection(key, file, doll.audioLooping() ? elapsed % seconds : elapsed,
                doll.audioLooping(), null, null, false);
    }

    private static boolean canPlayAtCurrentVolume(SoundSource source) {
        var options = Minecraft.getInstance().options;
        return options.getSoundSourceVolume(SoundSource.MASTER) > 0.0F
                && options.getSoundSourceVolume(source) > 0.0F;
    }

    static void stop(DollBlockEntity doll) {
        Playback previous = PLAYING.remove(doll);
        if (previous != null && previous.sound() != null) {
            Minecraft.getInstance().getSoundManager().stop(previous.sound());
        }
    }

    public static void audioReady(net.minecraft.core.BlockPos pos) {
        if (Minecraft.getInstance().level != null
                && Minecraft.getInstance().level.getBlockEntity(pos) instanceof DollBlockEntity doll) {
            update(doll);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (++ticks < 1) return;
        ticks = 0;
        UPDATE_BUFFER.clear();
        UPDATE_BUFFER.addAll(PLAYING.keySet());
        for (int index = 0; index < UPDATE_BUFFER.size(); index++) update(UPDATE_BUFFER.get(index));
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ClientLevel level)) return;
        UPDATE_BUFFER.clear();
        UPDATE_BUFFER.addAll(PLAYING.keySet());
        for (int index = 0; index < UPDATE_BUFFER.size(); index++) {
            DollBlockEntity doll = UPDATE_BUFFER.get(index);
            if (doll.getLevel() == level) stop(doll);
        }
        UPDATE_BUFFER.clear();
    }
}
