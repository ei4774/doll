package dev.tiningdoll.client;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.sounds.AudioStream;
import net.sourceforge.jaad.SampleBuffer;
import net.sourceforge.jaad.aac.Decoder;
import net.sourceforge.jaad.mp4.MP4Container;
import net.sourceforge.jaad.mp4.MP4InputStream;
import net.sourceforge.jaad.mp4.api.AudioTrack;
import net.sourceforge.jaad.mp4.boxes.Box;
import net.sourceforge.jaad.mp4.boxes.BoxFactory;
import net.sourceforge.jaad.mp4.boxes.BoxTypes;
import net.sourceforge.jaad.mp4.boxes.impl.TrackExtendsBox;
import net.sourceforge.jaad.mp4.boxes.impl.TrackFragmentHeaderBox;
import net.sourceforge.jaad.mp4.boxes.impl.TrackFragmentRunBox;
import net.sourceforge.jaad.mp4.boxes.impl.TrackHeaderBox;

final class M4aAudioStream implements AudioStream {
    private record Sample(long offset, int size) {
    }

    private final Path path;
    private final boolean looping;
    private MP4InputStream input;
    private AudioTrack track;
    private Decoder decoder;
    private AudioFormat format;
    private List<Sample> fragments = List.of();
    private int fragmentIndex;
    private ByteBuffer pending = ByteBuffer.allocate(0);
    private boolean closed;

    M4aAudioStream(Path path, boolean looping) throws IOException {
        this.path = path;
        this.looping = looping;
        try {
            open();
            if (!decodeNextFrame()) throw new IOException("M4A file contains no AAC audio frames: " + path);
        } catch (IOException | RuntimeException failure) {
            close();
            throw new IOException("Could not open AAC/M4A file: " + path, failure);
        }
    }

    @Override
    public AudioFormat getFormat() {
        return format;
    }

    @Override
    public ByteBuffer read(int byteCount) throws IOException {
        if (closed) return ByteBuffer.allocateDirect(0);
        int frameSize = format.getFrameSize();
        int capacity = Math.max(frameSize, byteCount - byteCount % frameSize);
        ByteBuffer output = ByteBuffer.allocateDirect(capacity);
        while (output.hasRemaining()) {
            if (!pending.hasRemaining() && !decodeNextFrame()) break;
            int count = Math.min(output.remaining(), pending.remaining());
            count -= count % frameSize;
            if (count == 0) break;
            int limit = pending.limit();
            pending.limit(pending.position() + count);
            output.put(pending);
            pending.limit(limit);
        }
        return output.flip();
    }

    private void open() throws IOException {
        input = MP4InputStream.open(new RandomAccessFile(path.toFile(), "r"));
        MP4Container container = new MP4Container(input);
        var movie = container.getMovie();
        if (movie == null) throw new IOException("M4A file has no movie metadata");
        var audio = movie.getTracks(AudioTrack.AudioCodec.AAC);
        if (audio.isEmpty()) throw new IOException("Only unencrypted AAC M4A audio is supported (not ALAC)");
        track = (AudioTrack)audio.getFirst();
        if (track.getProtection() != null || track.getDecoderSpecificInfo() == null) {
            throw new IOException("Encrypted M4A audio is not supported");
        }
        decoder = Decoder.create(track.getDecoderSpecificInfo().getData());
        fragments = track.hasMoreFrames() ? List.of() : readFragmentSamples(container);
        fragmentIndex = 0;
    }

    private List<Sample> readFragmentSamples(MP4Container container) throws IOException {
        Box movie = container.getBoxes().stream().filter(box -> box.getType() == BoxTypes.MOVIE_BOX)
                .findFirst().orElseThrow(() -> new IOException("Missing M4A movie box"));
        long trackId = -1;
        for (Box candidate : movie.getChildren(BoxTypes.TRACK_BOX)) {
            Box media = candidate.getChild(BoxTypes.MEDIA_BOX);
            Box table = media.getChild(BoxTypes.MEDIA_INFORMATION_BOX).getChild(BoxTypes.SAMPLE_TABLE_BOX);
            Box description = table.getChild(BoxTypes.SAMPLE_DESCRIPTION_BOX);
            if (!description.getChildren().isEmpty()
                    && description.getChildren().getFirst().getType() == BoxTypes.MP4A_SAMPLE_ENTRY) {
                trackId = ((TrackHeaderBox)candidate.getChild(BoxTypes.TRACK_HEADER_BOX)).getTrackID();
                break;
            }
        }
        if (trackId < 0) throw new IOException("Missing AAC track for fragmented M4A");
        long defaultSize = 0;
        Box extendsBox = movie.getChild(BoxTypes.MOVIE_EXTENDS_BOX);
        if (extendsBox != null) {
            for (Box child : extendsBox.getChildren(BoxTypes.TRACK_EXTENDS_BOX)) {
                TrackExtendsBox defaults = (TrackExtendsBox)child;
                if (defaults.getTrackID() == trackId) defaultSize = defaults.getDefaultSampleSize();
            }
        }

        List<Sample> samples = new ArrayList<>();
        input.seek(0);
        while (input.hasLeft()) {
            Box box = BoxFactory.parseBox(null, input);
            if (box.getType() != BoxTypes.MOVIE_FRAGMENT_BOX) continue;
            for (Box fragment : box.getChildren(BoxTypes.TRACK_FRAGMENT_BOX)) {
                TrackFragmentHeaderBox header = (TrackFragmentHeaderBox)fragment.getChild(BoxTypes.TRACK_FRAGMENT_HEADER_BOX);
                if (header.getTrackID() != trackId) continue;
                long base = header.isBaseDataOffsetPresent() ? header.getBaseDataOffset() : box.getOffset();
                long offset = box.getOffset() + box.getSize() + 8;
                long sizeDefault = header.isDefaultSampleSizePresent() ? header.getDefaultSampleSize() : defaultSize;
                for (Box child : fragment.getChildren(BoxTypes.TRACK_FRAGMENT_RUN_BOX)) {
                    TrackFragmentRunBox run = (TrackFragmentRunBox)child;
                    if (run.isDataOffsetPresent()) offset = base + (int)run.getDataOffset();
                    for (int index = 0; index < run.getSampleCount(); index++) {
                        long size = run.isSampleSizePresent() ? run.getSampleSize()[index] : sizeDefault;
                        if (size <= 0 || size > 1_048_576 || offset < 0) {
                            throw new IOException("Invalid AAC sample in fragmented M4A");
                        }
                        samples.add(new Sample(offset, (int)size));
                        offset = Math.addExact(offset, size);
                    }
                }
            }
        }
        return samples;
    }

    private byte[] nextFrame() throws IOException {
        if (fragmentIndex < fragments.size()) {
            Sample sample = fragments.get(fragmentIndex++);
            input.seek(sample.offset());
            byte[] data = new byte[sample.size()];
            input.readBytes(data);
            return data;
        }
        if (!track.hasMoreFrames()) return null;
        return track.readNextFrame().getData();
    }

    private boolean decodeNextFrame() throws IOException {
        if (closed) return false;
        try {
            byte[] frame = nextFrame();
            if (frame == null && looping) {
                input.close();
                open();
                frame = nextFrame();
            }
            if (frame == null) return false;
            SampleBuffer samples = new SampleBuffer();
            samples.setBigEndian(false);
            decoder.decodeFrame(frame, samples);
            if (samples.getChannels() < 1 || samples.getChannels() > 2 || samples.getData().length == 0) {
                throw new IOException("AAC audio must decode to mono or stereo PCM");
            }
            AudioFormat decoded = new AudioFormat(samples.getSampleRate(), 16, samples.getChannels(), true, false);
            if (format == null) format = decoded;
            else if (!format.matches(decoded)) throw new IOException("AAC format changes within the file");
            pending = ByteBuffer.wrap(samples.getData());
            return true;
        } catch (RuntimeException failure) {
            throw new IOException("Could not decode AAC/M4A audio: " + path, failure);
        }
    }

    @Override
    public void close() throws IOException {
        closed = true;
        if (input != null) {
            input.close();
            input = null;
        }
    }
}
