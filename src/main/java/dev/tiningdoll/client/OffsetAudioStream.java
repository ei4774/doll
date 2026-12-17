package dev.tiningdoll.client;

import java.io.IOException;
import java.nio.ByteBuffer;
import net.minecraft.client.sounds.AudioStream;

final class OffsetAudioStream implements AudioStream {
    private final AudioStream source;
    private final int frameSize;
    private long framesToSkip;
    private ByteBuffer pending = ByteBuffer.allocate(0);

    OffsetAudioStream(AudioStream source, double offsetSeconds) {
        this.source = source;
        this.frameSize = Math.max(1, source.getFormat().getFrameSize());
        double frames = offsetSeconds * source.getFormat().getSampleRate();
        this.framesToSkip = frames >= Long.MAX_VALUE ? Long.MAX_VALUE : (long)frames;
    }

    @Override
    public javax.sound.sampled.AudioFormat getFormat() {
        return source.getFormat();
    }

    @Override
    public ByteBuffer read(int byteCount) throws IOException {
        int capacity = Math.max(frameSize, byteCount - byteCount % frameSize);
        ByteBuffer output = ByteBuffer.allocateDirect(capacity);
        while (output.hasRemaining()) {
            if (!pending.hasRemaining()) {
                long skipBytes = framesToSkip > Long.MAX_VALUE / frameSize
                        ? Long.MAX_VALUE : framesToSkip * frameSize;
                int request = framesToSkip > 0
                        ? (int)Math.min(65_536L, skipBytes)
                        : output.remaining();
                request -= request % frameSize;
                pending = source.read(Math.max(frameSize, request));
                if (!pending.hasRemaining()) break;
            }

            if (framesToSkip > 0) {
                int discard = (int)Math.min((long)pending.remaining(), framesToSkip * frameSize);
                discard -= discard % frameSize;
                if (discard == 0) break;
                pending.position(pending.position() + discard);
                framesToSkip -= discard / frameSize;
                continue;
            }

            int copy = Math.min(output.remaining(), pending.remaining());
            copy -= copy % frameSize;
            if (copy == 0) break;
            int limit = pending.limit();
            pending.limit(pending.position() + copy);
            output.put(pending);
            pending.limit(limit);
        }
        return output.flip();
    }

    @Override
    public void close() throws IOException {
        source.close();
    }
}
