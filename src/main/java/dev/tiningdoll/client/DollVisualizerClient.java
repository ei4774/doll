package dev.tiningdoll.client;

import com.mojang.logging.LogUtils;
import dev.tiningdoll.DollBlockEntity;
import dev.tiningdoll.DollMod;
import dev.tiningdoll.DollMotion;
import dev.tiningdoll.DollPlaybackMode;
import dev.tiningdoll.DollSpectrum;
import dev.tiningdoll.DollVisualizerBlockEntity;
import dev.tiningdoll.DollVisualizerRows;
import dev.tiningdoll.DollVisualizerPayloads;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.joml.Matrix4f;
import org.slf4j.Logger;

@EventBusSubscriber(modid = DollMod.MOD_ID, value = Dist.CLIENT)
public final class DollVisualizerClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<DollVisualizerBlockEntity, Playback> ACTIVE = new IdentityHashMap<>();
    private static final Map<BlockPos, Link> LINKS = new HashMap<>();
    private static final Map<String, CompletableFuture<DollSpectrum>> ANALYSES = new LinkedHashMap<>();
    private static final int MAX_CACHED_TRACKS = 4;
    private static final List<DollVisualizerBlockEntity> UPDATE_BUFFER = new ArrayList<>();

    private record Link(DollVisualizerBlockEntity controller, int bar, int bars) {
    }

    private static final class Playback {
        private final String key;
        private CompletableFuture<DollSpectrum> analysis;
        private DollSpectrum spectrum;
        private Path file;
        private Sound recordSound;
        private SoundEvent recordEvent;
        private SoundInstance sound;
        private List<BlockPos> linked = List.of();
        private long lastAttemptTick = Long.MIN_VALUE;
        private long finishedForStart = Long.MIN_VALUE;
        private boolean failed;

        private Playback(String key) {
            this.key = key;
        }
    }

    private DollVisualizerClient() {
    }

    public static void update(DollVisualizerBlockEntity controller) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!(controller.getLevel() instanceof ClientLevel level) || level != minecraft.level
                || controller.isRemoved() || !controller.playing()) {
            stop(controller);
            return;
        }
        String key = controller.startedAt() + ":" + controller.selectedFile() + ":" + controller.audioSha256()
                + ":" + controller.playbackMode().ordinal() + ":" + itemKey(controller.activeRecord())
                + ":" + itemKey(controller.record());
        Playback state = ACTIVE.get(controller);
        boolean linksChanged = false;
        if (state == null || !state.key.equals(key)) {
            if (state != null) stopSound(state);
            state = new Playback(key);
            ACTIVE.put(controller, state);
            linksChanged = true;
        }
        List<BlockPos> connected = controller.connectedDolls();
        if (linksChanged || !state.linked.equals(connected)) {
            state.linked = List.copyOf(connected);
            rebuildLinks();
        }
        if (minecraft.player == null || minecraft.player.distanceToSqr(controller.getBlockPos().getCenter()) > 4096.0D) {
            stopSound(state);
            return;
        }
        if (state.analysis == null && !state.failed) prepare(controller, state);
        if (state.analysis == null || !state.analysis.isDone() || state.failed) return;
        try {
            state.spectrum = state.analysis.getNow(null);
        } catch (CompletionException failure) {
            state.failed = true;
            LOGGER.warn("Could not analyze Doll visualizer audio at {}", controller.getBlockPos(), failure.getCause());
            return;
        }
        if (state.spectrum == null) return;
        boolean looping = controller.playbackMode() == DollPlaybackMode.SINGLE_LOOP;
        double elapsed = elapsed(controller, 0.0F);
        if (!looping && elapsed >= state.spectrum.durationSeconds() - 0.05D) {
            if (state.finishedForStart != controller.startedAt()) {
                state.finishedForStart = controller.startedAt();
                DollVisualizerPayloads.requestNext(controller.getBlockPos(), controller.startedAt());
            }
            return;
        }
        if (minecraft.options.getSoundSourceVolume(SoundSource.MASTER) <= 0.0F
                || minecraft.options.getSoundSourceVolume(SoundSource.RECORDS) <= 0.0F) {
            stopSound(state);
            return;
        }
        if (state.sound != null && minecraft.getSoundManager().isActive(state.sound)) return;
        if (state.lastAttemptTick != Long.MIN_VALUE && level.getGameTime() - state.lastAttemptTick < 20L) return;
        stopSound(state);
        state.lastAttemptTick = level.getGameTime();
        double offset = looping ? elapsed % state.spectrum.durationSeconds() : elapsed;
        state.sound = state.recordSound == null
                ? new DollAudioSoundInstance(state.file, looping, controller.getBlockPos(), offset)
                : new DollRecordSoundInstance(state.recordEvent, state.recordSound,
                        controller.getBlockPos(), offset, looping);
        minecraft.getSoundManager().play(state.sound);
    }

    private static void prepare(DollVisualizerBlockEntity controller, Playback state) {
        if (!controller.selectedFile().isEmpty()) {
            state.file = DollAudioClientCache.find(controller.audioSha256());
            if (state.file == null) {
                DollAudioClientCache.request(controller.getBlockPos(), controller.audioSha256());
                return;
            }
            Path file = state.file;
            state.analysis = analysis("file:" + controller.audioSha256(), () -> DollAudioStreams.open(file, false));
            return;
        }
        ItemStack active = controller.activeRecord().isEmpty() ? controller.record() : controller.activeRecord();
        var song = JukeboxSong.fromStack(controller.getLevel().registryAccess(), active);
        if (song.isEmpty()) {
            state.failed = true;
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        state.recordEvent = song.get().value().soundEvent().value();
        var events = minecraft.getSoundManager().getSoundEvent(state.recordEvent.getLocation());
        if (events == null) {
            state.failed = true;
            return;
        }
        Sound original = events.getSound(RandomSource.create(controller.getBlockPos().asLong() ^ controller.startedAt()));
        state.recordSound = new Sound(original.getLocation(), original.getVolume(), original.getPitch(),
                original.getWeight(), original.getType(), true, original.shouldPreload(), 64);
        ResourceLocation resource = state.recordSound.getPath();
        var resources = minecraft.getResourceManager();
        state.analysis = analysis("record:" + resource, () -> {
            var input = resources.open(resource);
            try {
                return new JOrbisAudioStream(input);
            } catch (IOException | RuntimeException failure) {
                input.close();
                throw failure;
            }
        });
    }

    @FunctionalInterface
    private interface StreamFactory {
        AudioStream open() throws IOException;
    }

    private static CompletableFuture<DollSpectrum> analysis(String key, StreamFactory source) {
        CompletableFuture<DollSpectrum> cached = ANALYSES.get(key);
        if (cached != null) return cached;
        // Keep only a small reusable catalog; active controllers retain their own analysis futures.
        if (ANALYSES.size() >= MAX_CACHED_TRACKS) ANALYSES.remove(ANALYSES.keySet().iterator().next());
        CompletableFuture<DollSpectrum> future = CompletableFuture.supplyAsync(() -> {
            try (AudioStream stream = source.open()) {
                DollSpectrum.Builder builder = new DollSpectrum.Builder(stream.getFormat());
                while (true) {
                    var pcm = stream.read(65536);
                    if (!pcm.hasRemaining()) break;
                    builder.accept(pcm);
                }
                return builder.finish();
            } catch (IOException | RuntimeException failure) {
                throw new CompletionException(failure);
            }
        }, Util.nonCriticalIoPool());
        ANALYSES.put(key, future);
        return future;
    }

    public static boolean controls(DollBlockEntity doll) {
        return link(doll) != null;
    }

    public static float heightScale(DollBlockEntity doll, float partialTick) {
        Link link = link(doll);
        if (link == null) return 1.0F;
        Playback state = ACTIVE.get(link.controller());
        if (state == null || state.spectrum == null) return 1.0F;
        float energy = state.spectrum.level(elapsed(link.controller(), partialTick), link.bar(), link.bars());
        return DollSpectrum.heightScale(energy, link.controller().amplitudeTenths());
    }

    public static Matrix4f transform(DollBlockEntity doll, float partialTick) {
        if (!controls(doll)) {
            return DollMotion.configuredTransform(doll.settings(), doll.spinDegrees(partialTick), doll.visualStretch(partialTick));
        }
        return DollMotion.configuredTransform(doll.settings(), doll.spinDegrees(partialTick), 0.0D)
                .translate(0.5F, 0.0F, 0.5F).scale(1.0F, heightScale(doll, partialTick), 1.0F)
                .translate(-0.5F, 0.0F, -0.5F);
    }

    static double renderRadius(DollBlockEntity doll) {
        return DollVisual.renderRadius(doll.renderStack())
                * (controls(doll) ? DollVisualizerRows.MAX_STRETCH : 1.0D);
    }

    private static String itemKey(ItemStack stack) {
        if (stack.isEmpty()) return "";
        return BuiltInRegistries.ITEM.getKey(stack.getItem()) + ":" + stack.getComponents().hashCode();
    }

    private static Link link(DollBlockEntity doll) {
        Link link = LINKS.get(doll.getBlockPos());
        if (link == null || link.controller().isRemoved() || !link.controller().playing()
                || link.controller().getLevel() != doll.getLevel()) return null;
        return link;
    }

    private static double elapsed(DollVisualizerBlockEntity controller, float partialTick) {
        return Math.max(0.0D, controller.getLevel().getGameTime() - controller.startedAt() + partialTick) / 20.0D;
    }

    private static void rebuildLinks() {
        LINKS.clear();
        List<DollVisualizerBlockEntity> controllers = new ArrayList<>(ACTIVE.keySet());
        controllers.sort(Comparator.comparingLong(controller -> controller.getBlockPos().asLong()));
        for (DollVisualizerBlockEntity controller : controllers) {
            if (controller.isRemoved() || !controller.playing()) continue;
            List<BlockPos> linked = controller.connectedDolls();
            for (int bar = 0; bar < linked.size(); bar++) {
                LINKS.putIfAbsent(linked.get(bar).immutable(), new Link(controller, bar, linked.size()));
            }
        }
    }

    public static void stop(DollVisualizerBlockEntity controller) {
        Playback state = ACTIVE.remove(controller);
        if (state != null) {
            stopSound(state);
            rebuildLinks();
        }
    }

    public static void audioReady(BlockPos pos) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getBlockEntity(pos) instanceof DollVisualizerBlockEntity controller) update(controller);
    }

    private static void stopSound(Playback state) {
        if (state.sound != null) Minecraft.getInstance().getSoundManager().stop(state.sound);
        state.sound = null;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        UPDATE_BUFFER.clear();
        UPDATE_BUFFER.addAll(ACTIVE.keySet());
        for (int index = 0; index < UPDATE_BUFFER.size(); index++) update(UPDATE_BUFFER.get(index));
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ClientLevel level)) return;
        UPDATE_BUFFER.clear();
        UPDATE_BUFFER.addAll(ACTIVE.keySet());
        for (int index = 0; index < UPDATE_BUFFER.size(); index++) {
            DollVisualizerBlockEntity controller = UPDATE_BUFFER.get(index);
            if (controller.getLevel() == level) stop(controller);
        }
        UPDATE_BUFFER.clear();
    }
}
