package com.g2806.gmicvoicechat;

/**
 * Turns the PCM a phone sends (any rate, mono or stereo, 8 or 16 bit) into
 * what Simple Voice Chat takes: 48 kHz, mono, 16-bit little endian. It keeps
 * its position between calls, so packet boundaries stay continuous.
 *
 * Same method as GMic Windows' PcmMonoConverter: each output sample is
 * interpolated between two neighbouring input frames.
 */
public final class PcmConverter {

    private final int sourceRate;
    private final int channels;
    private final int bytesPerSample;
    private double position;
    private int last;
    private byte[] output = new byte[0];
    private int outputLength;

    public PcmConverter(int sourceRate, int channels, int bitsPerSample) {
        this.sourceRate = Math.max(1, sourceRate);
        this.channels = Math.max(1, channels);
        this.bytesPerSample = bitsPerSample == 8 ? 1 : 2;
    }

    /** Converts one chunk. {@link #output()} and {@link #length()} hold the result until the next call. */
    public void convert(byte[] data, int offset, int count) {
        outputLength = 0;
        int frameBytes = bytesPerSample * channels;
        int frames = count / frameBytes;
        if (frames == 0) {
            return;
        }

        double step = (double) sourceRate / TapProtocol.SAMPLE_RATE;
        int maxBytes = ((int) (frames / step) + 2) * 2;
        if (output.length < maxBytes) {
            output = new byte[maxBytes];
        }

        double at = position;
        while (at < frames) {
            int index = (int) at;
            double fraction = at - index;

            // The frame before the first one of this chunk is the last of the previous chunk.
            int before = index == 0 ? last : mono(data, offset, index - 1);
            int current = mono(data, offset, index);
            int sample = (int) (before + (current - before) * fraction);

            output[outputLength++] = (byte) sample;
            output[outputLength++] = (byte) (sample >> 8);
            at += step;
        }

        position = at - frames;
        last = mono(data, offset, frames - 1);
    }

    public byte[] output() {
        return output;
    }

    public int length() {
        return outputLength;
    }

    private int mono(byte[] data, int offset, int frame) {
        int at = offset + frame * bytesPerSample * channels;
        int sum = 0;
        for (int channel = 0; channel < channels; channel++) {
            if (bytesPerSample == 1) {
                // 8-bit PCM is unsigned, centred on 128.
                sum += ((data[at] & 0xFF) - 128) << 8;
                at += 1;
            } else {
                sum += (short) ((data[at] & 0xFF) | (data[at + 1] << 8));
                at += 2;
            }
        }
        return sum / channels;
    }
}
