package dev.tiningdoll.client;

import java.util.concurrent.CompletableFuture;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

public final class DollRecordSoundInstance extends AbstractSoundInstance {
    private final double offsetSeconds;

    public DollRecordSoundInstance(SoundEvent event, Sound sound, BlockPos pos, double offsetSeconds) {
        this(event, sound, pos, offsetSeconds, false);
    }

    public DollRecordSoundInstance(SoundEvent event, Sound sound, BlockPos pos, double offsetSeconds, boolean looping) {
        super(event, SoundSource.RECORDS, RandomSource.create());
        this.sound = sound;
        this.volume = 1.0F;
        this.looping = looping;
        this.x = pos.getX() + 0.5D;
        this.y = pos.getY() + 0.5D;
        this.z = pos.getZ() + 0.5D;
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
        return buffers.getStream(sound.getPath(), looping)
                .thenApply(stream -> DollAudioStreams.skip(stream, offsetSeconds));
    }
}
