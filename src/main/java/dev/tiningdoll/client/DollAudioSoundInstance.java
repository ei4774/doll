package dev.tiningdoll.client;

import com.mojang.logging.LogUtils;
import dev.tiningdoll.ModSounds;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.client.sounds.LoopingAudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.Util;
import org.slf4j.Logger;

public final class DollAudioSoundInstance extends AbstractSoundInstance {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final Path file;
    private final double offsetSeconds;

    public DollAudioSoundInstance(Path file, boolean looping, BlockPos pos) {
        this(file, looping, pos, 0.0D);
    }

    public DollAudioSoundInstance(Path file, boolean looping, BlockPos pos, double offsetSeconds) {
        super(ModSounds.DOLL_PRESS.get(), SoundSource.RECORDS, RandomSource.create());
        this.file = file;
        this.looping = looping;
        this.volume = 1.0F;
        this.x = pos.getX() + 0.5D;
        this.y = pos.getY() + 0.5D;
        this.z = pos.getZ() + 0.5D;
        this.sound = new Sound(ResourceLocation.fromNamespaceAndPath("doll", "config_audio"),
                ConstantFloat.of(1.0F), ConstantFloat.of(1.0F), 1, Sound.Type.FILE, true, false, 64);
        this.offsetSeconds = Math.max(0.0D, offsetSeconds);
    }

    @Override
    public WeighedSoundEvents resolve(SoundManager manager) {
        return manager.getSoundEvent(getLocation());
    }

    @Override
    public Sound getSound() {
        return sound;
    }

    @Override
    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean looping) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return DollAudioStreams.open(file, looping, offsetSeconds);
            } catch (IOException | RuntimeException failure) {
                LOGGER.warn("Could not decode Doll audio file {}", file, failure);
                throw new java.util.concurrent.CompletionException(failure);
            }
        }, Util.nonCriticalIoPool());
    }
}
