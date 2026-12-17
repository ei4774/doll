package dev.tiningdoll;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import javax.sound.sampled.AudioFormat;

public final class DollSpectrum {
    public static final int BANDS = 32;
    public static final int FRAMES_PER_SECOND = 20;
    public static final int MAX_SECONDS = 7200;
    private static final int FFT_SIZE = 2048;
    private final byte[] levels;
    private final double seconds;

    private DollSpectrum(byte[] levels, double seconds) {
        this.levels = levels;
        this.seconds = seconds;
    }

    public double durationSeconds() {
        return seconds;
    }

    public int frameCount() {
        return levels.length / BANDS;
    }

    public static float heightScale(float energy, int amplitudeTenths) {
        double level = Float.isFinite(energy) ? Math.clamp(energy, 0.0F, 1.0F) : 0.0D;
        double amplitude = Math.clamp(amplitudeTenths, 2, 50) / 10.0D;
        return (float)Math.clamp(1.0D + 19.0D * level * amplitude, 1.0D, 20.0D);
    }

    public float level(double elapsedSeconds, int bar, int bars) {
        if (levels.length == 0 || !Double.isFinite(elapsedSeconds) || bars < 1) return 0.0F;
        double position = Math.max(0.0D, elapsedSeconds % seconds) * FRAMES_PER_SECOND;
        int first = Math.min(frameCount() - 1, (int)position);
        int second = Math.min(frameCount() - 1, first + 1);
        double blend = Math.min(1.0D, position - first);
        float before = frameLevel(first, bar, bars);
        float after = frameLevel(second, bar, bars);
        return (float)(before + (after - before) * blend);
    }

    private float frameLevel(int frame, int bar, int bars) {
        int clamped = Math.clamp(bar, 0, bars - 1);
        if (bars > BANDS) {
            double position = clamped * (BANDS - 1.0D) / (bars - 1.0D);
            int low = (int)Math.floor(position);
            int high = Math.min(BANDS - 1, low + 1);
            float mix = (float)(position - low);
            float before = sampleBand(frame, low);
            return before + (sampleBand(frame, high) - before) * mix;
        }
        int low = clamped * BANDS / bars;
        int high = Math.max(low + 1, (clamped + 1) * BANDS / bars);
        float level = 0.0F;
        for (int band = low; band < Math.min(BANDS, high); band++) {
            level = Math.max(level, sampleBand(frame, band));
        }
        return level;
    }

    private float sampleBand(int frame, int band) {
        return (levels[frame * BANDS + band] & 255) / 255.0F;
    }

    public static final class Builder {
        private final int channels;
        private final int frameBytes;
        private final double sampleRate;
        private final boolean bigEndian;
        private final byte[] pending;
        private final double[] samples = new double[FFT_SIZE];
        private final double[] real = new double[FFT_SIZE];
        private final double[] imaginary = new double[FFT_SIZE];
        private final double[] window = new double[FFT_SIZE];
        private final int[] firstBin = new int[BANDS];
        private final int[] lastBin = new int[BANDS];
        private final ByteArrayOutputStream output = new ByteArrayOutputStream();
        private int pendingBytes;
        private long sampleFrames;
        private long nextFrame;
        private long lastAnalyzedSample;
        private int cursor;
        private int analysisFrames;

        public Builder(AudioFormat format) {
            if (!AudioFormat.Encoding.PCM_SIGNED.equals(format.getEncoding()) || format.getSampleSizeInBits() != 16
                    || format.getChannels() < 1 || format.getChannels() > 8
                    || !Float.isFinite(format.getSampleRate()) || format.getSampleRate() < 8000.0F
                    || format.getSampleRate() > 192000.0F || format.getFrameSize() < format.getChannels() * 2) {
                throw new IllegalArgumentException("Unsupported spectrum PCM format: " + format);
            }
            channels = format.getChannels();
            frameBytes = format.getFrameSize();
            sampleRate = format.getSampleRate();
            bigEndian = format.isBigEndian();
            pending = new byte[frameBytes];
            nextFrame = Math.round(sampleRate / FRAMES_PER_SECOND);
            for (int index = 0; index < FFT_SIZE; index++) {
                window[index] = 0.5D - 0.5D * Math.cos(2.0D * Math.PI * index / FFT_SIZE);
            }
            double lowest = Math.max(30.0D, sampleRate / FFT_SIZE);
            double highest = Math.min(16000.0D, sampleRate * 0.49D);
            for (int band = 0; band < BANDS; band++) {
                double left = lowest * Math.pow(highest / lowest, band / (double)BANDS);
                double right = lowest * Math.pow(highest / lowest, (band + 1.0D) / BANDS);
                firstBin[band] = Math.clamp((int)Math.round(left * FFT_SIZE / sampleRate), 1, FFT_SIZE / 2 - 1);
                lastBin[band] = Math.clamp((int)Math.round(right * FFT_SIZE / sampleRate),
                        firstBin[band] + 1, FFT_SIZE / 2);
            }
        }

        public void accept(ByteBuffer pcm) {
            while (pcm.hasRemaining()) {
                int count = Math.min(frameBytes - pendingBytes, pcm.remaining());
                pcm.get(pending, pendingBytes, count);
                pendingBytes += count;
                if (pendingBytes < frameBytes) continue;
                if (sampleFrames >= sampleRate * MAX_SECONDS) {
                    throw new IllegalArgumentException("Audio exceeds two-hour spectrum analysis limit");
                }
                double mono = 0.0D;
                for (int channel = 0; channel < channels; channel++) {
                    int offset = channel * 2;
                    int low = pending[offset + (bigEndian ? 1 : 0)] & 255;
                    int high = pending[offset + (bigEndian ? 0 : 1)];
                    mono += (short)(high << 8 | low) / 32768.0D;
                }
                samples[cursor] = mono / channels;
                cursor = (cursor + 1) & (FFT_SIZE - 1);
                pendingBytes = 0;
                sampleFrames++;
                if (sampleFrames >= nextFrame) {
                    analyzeFrame();
                    nextFrame = Math.round((analysisFrames + 1.0D) * sampleRate / FRAMES_PER_SECOND);
                }
            }
        }

        public DollSpectrum finish() {
            if (sampleFrames == 0) throw new IllegalArgumentException("Audio contains no PCM samples");
            if (analysisFrames == 0 || sampleFrames > lastAnalyzedSample) {
                analyzeFrame();
            }
            return new DollSpectrum(output.toByteArray(), sampleFrames / sampleRate);
        }

        private void analyzeFrame() {
            for (int index = 0; index < FFT_SIZE; index++) {
                real[index] = samples[(cursor + index) & (FFT_SIZE - 1)] * window[index];
                imaginary[index] = 0.0D;
            }
            fft(real, imaginary);
            for (int band = 0; band < BANDS; band++) {
                double power = 0.0D;
                for (int bin = firstBin[band]; bin < lastBin[band]; bin++) {
                    power += real[bin] * real[bin] + imaginary[bin] * imaginary[bin];
                }
                double amplitude = 4.0D * Math.sqrt(power) / FFT_SIZE;
                double level = amplitude < 0.001D ? 0.0D : Math.sqrt(Math.min(1.0D, amplitude * 2.0D));
                output.write((int)Math.round(255.0D * level));
            }
            analysisFrames++;
            lastAnalyzedSample = sampleFrames;
        }
    }

    private static void fft(double[] real, double[] imaginary) {
        for (int index = 1, reverse = 0; index < FFT_SIZE; index++) {
            int bit = FFT_SIZE >> 1;
            for (; (reverse & bit) != 0; bit >>= 1) reverse ^= bit;
            reverse ^= bit;
            if (index < reverse) {
                double swap = real[index];
                real[index] = real[reverse];
                real[reverse] = swap;
            }
        }
        for (int length = 2; length <= FFT_SIZE; length <<= 1) {
            double angle = -2.0D * Math.PI / length;
            double stepReal = Math.cos(angle);
            double stepImaginary = Math.sin(angle);
            for (int start = 0; start < FFT_SIZE; start += length) {
                double rotationReal = 1.0D;
                double rotationImaginary = 0.0D;
                for (int offset = 0; offset < length / 2; offset++) {
                    int even = start + offset;
                    int odd = even + length / 2;
                    double oddReal = real[odd] * rotationReal - imaginary[odd] * rotationImaginary;
                    double oddImaginary = real[odd] * rotationImaginary + imaginary[odd] * rotationReal;
                    real[odd] = real[even] - oddReal;
                    imaginary[odd] = imaginary[even] - oddImaginary;
                    real[even] += oddReal;
                    imaginary[even] += oddImaginary;
                    double nextReal = rotationReal * stepReal - rotationImaginary * stepImaginary;
                    rotationImaginary = rotationReal * stepImaginary + rotationImaginary * stepReal;
                    rotationReal = nextReal;
                }
            }
        }
    }
}
