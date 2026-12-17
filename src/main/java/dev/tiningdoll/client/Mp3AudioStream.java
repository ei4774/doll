package dev.tiningdoll.client;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.BitstreamException;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.DecoderException;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.sounds.AudioStream;

final class Mp3AudioStream implements AudioStream {
    private final Path path;
    private final boolean looping;
    private Bitstream bitstream;
    private Decoder decoder;
    private AudioFormat format;
    private ByteBuffer pending = ByteBuffer.allocate(0);
    private boolean closed;

    Mp3AudioStream(Path path, boolean looping) throws IOException {
        this.path = path;
        this.looping = looping;
        open();
        if (!decodeNextFrame()) throw new IOException("MP3 file contains no audio frames: " + path);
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
        while (output.hasRemaining()) {
            if (!pending.hasRemaining() && !decodeNextFrame()) break;
            int count = Math.min(output.remaining(), pending.remaining());
            count -= count % frameSize;
            if (count == 0) break;
            int oldLimit = pending.limit();
            pending.limit(pending.position() + count);
            output.put(pending);
            pending.limit(oldLimit);
        }
        output.flip();
        return output;
    }

    private void open() throws IOException {
        try {
            bitstream = new Bitstream(new BufferedInputStream(Files.newInputStream(path)));
        } catch (RuntimeException failure) {
            throw new IOException("Could not open MP3 file: " + path, failure);
        }
        decoder = new Decoder();
    }

    private boolean decodeNextFrame() throws IOException {
        while (!closed) {
            try {
                Header header = bitstream.readFrame();
                if (header == null) {
                    closeBitstream();
                    if (!looping) {
                        closed = true;
                        return false;
                    }
                    open();
                    header = bitstream.readFrame();
                    if (header == null) {
                        closeBitstream();
                        closed = true;
                        return false;
                    }
                }

                SampleBuffer samples = (SampleBuffer)decoder.decodeFrame(header, bitstream);
                bitstream.closeFrame();
                if (format == null) {
                    format = new AudioFormat(samples.getSampleFrequency(), 16,
                            samples.getChannelCount(), true, false);
                }
                short[] pcm = samples.getBuffer();
                int length = samples.getBufferLength();
                ByteBuffer decoded = ByteBuffer.allocate(length * 2);
                for (int index = 0; index < length; index++) {
                    short sample = pcm[index];
                    decoded.put((byte)(sample & 0xFF));
                    decoded.put((byte)((sample >>> 8) & 0xFF));
                }
                pending = decoded.flip();
                return pending.hasRemaining();
            } catch (DecoderException failure) {
                throw new IOException("Could not decode MP3 file: " + path, failure);
            } catch (BitstreamException failure) {
                throw new IOException("Could not read MP3 file: " + path, failure);
            }
        }
        return false;
    }

    @Override
    public void close() throws IOException {
        closed = true;
        closeBitstream();
    }

    private void closeBitstream() throws IOException {
        if (bitstream == null) return;
        try {
            bitstream.close();
        } catch (BitstreamException failure) {
            throw new IOException("Could not close MP3 stream: " + path, failure);
        }
    }
}
