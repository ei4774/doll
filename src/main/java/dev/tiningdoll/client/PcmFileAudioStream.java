package dev.tiningdoll.client;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import net.minecraft.client.sounds.AudioStream;

final class PcmFileAudioStream implements AudioStream {
    private final Path path;
    private final boolean looping;
    private final AudioFormat format;
    private AudioInputStream input;

    PcmFileAudioStream(Path path, boolean looping) throws IOException {
        this.path = path;
        this.looping = looping;
        this.input = open();
        this.format = this.input.getFormat();
    }

    @Override
    public AudioFormat getFormat() {
        return format;
    }

    @Override
    public ByteBuffer read(int byteCount) throws IOException {
        int frameSize = format.getFrameSize();
        int capacity = Math.max(frameSize, byteCount - byteCount % frameSize);
        ByteBuffer output = ByteBuffer.allocateDirect(capacity);
        byte[] buffer = new byte[Math.min(capacity, 8192)];
        boolean reopenedAtEof = false;

        while (output.hasRemaining()) {
            int requested = Math.min(buffer.length, output.remaining());
            requested -= requested % frameSize;
            if (requested == 0) break;
            int count = input.read(buffer, 0, requested);
            if (count < 0) {
                if (!looping || reopenedAtEof) break;
                input.close();
                input = open();
                reopenedAtEof = true;
                continue;
            }
            if (count == 0) continue;
            output.put(buffer, 0, count - count % frameSize);
            reopenedAtEof = false;
        }

        output.flip();
        return output;
    }

    private AudioInputStream open() throws IOException {
        AudioInputStream source;
        try {
            source = AudioSystem.getAudioInputStream(path.toFile());
        } catch (UnsupportedAudioFileException unsupported) {
            throw new IOException("Unsupported audio file: " + path, unsupported);
        }

        AudioFormat original = source.getFormat();
        int channels = original.getChannels();
        if (channels < 1 || channels > 2 || original.getSampleRate() <= 0) {
            source.close();
            throw new IOException("Audio must use mono or stereo PCM: " + path);
        }
        AudioFormat pcm = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, original.getSampleRate(),
                16, channels, channels * 2, original.getSampleRate(), false);
        try {
            return AudioSystem.getAudioInputStream(pcm, source);
        } catch (IllegalArgumentException unsupported) {
            source.close();
            throw new IOException("Could not decode audio file: " + path, unsupported);
        }
    }

    @Override
    public void close() throws IOException {
        input.close();
    }
}
