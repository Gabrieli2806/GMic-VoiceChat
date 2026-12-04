package com.g2806.gmicvoicechat;

/**
 * Samples waiting to be read, oldest first. When more arrive than fit, the
 * oldest go: for a voice, late audio is worse than lost audio.
 */
public final class AudioRing {

    private final short[] samples;
    private int readAt;
    private int count;

    public AudioRing(int capacity) {
        samples = new short[Math.max(1, capacity)];
    }

    /** Adds 16-bit little-endian PCM, scaled by {@code gain}. */
    public synchronized void write(byte[] pcm, int length, float gain) {
        int incoming = length / 2;
        int from = 0;
        if (incoming > samples.length) {
            from = incoming - samples.length;
        }

        for (int i = from; i < incoming; i++) {
            int value = (short) ((pcm[i * 2] & 0xFF) | (pcm[i * 2 + 1] << 8));
            if (gain != 1.0f) {
                value = Math.round(value * gain);
                if (value > Short.MAX_VALUE) value = Short.MAX_VALUE;
                else if (value < Short.MIN_VALUE) value = Short.MIN_VALUE;
            }

            if (count == samples.length) {
                readAt = (readAt + 1) % samples.length;
                count--;
            }
            samples[(readAt + count) % samples.length] = (short) value;
            count++;
        }
    }

    public synchronized int available() {
        return count;
    }

    /** Fills {@code out} completely, or returns false and takes nothing. */
    public synchronized boolean read(short[] out) {
        if (count < out.length) {
            return false;
        }
        for (int i = 0; i < out.length; i++) {
            out[i] = samples[(readAt + i) % samples.length];
        }
        readAt = (readAt + out.length) % samples.length;
        count -= out.length;
        return true;
    }

    public synchronized void clear() {
        readAt = 0;
        count = 0;
    }
}
