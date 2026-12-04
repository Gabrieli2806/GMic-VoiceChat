package com.g2806.gmicvoicechat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AudioRingTest {

    private static byte[] pcm(int... samples) {
        byte[] bytes = new byte[samples.length * 2];
        for (int i = 0; i < samples.length; i++) {
            bytes[i * 2] = (byte) samples[i];
            bytes[i * 2 + 1] = (byte) (samples[i] >> 8);
        }
        return bytes;
    }

    @Test
    void readsBackWhatWasWritten() {
        AudioRing ring = new AudioRing(8);
        ring.write(pcm(1, -2, 300, -400), 8, 1.0f);

        short[] out = new short[4];
        assertTrue(ring.read(out));
        assertArrayEquals(new short[]{1, -2, 300, -400}, out);
        assertEquals(0, ring.available());
    }

    @Test
    void aShortReadTakesNothing() {
        AudioRing ring = new AudioRing(8);
        ring.write(pcm(1, 2), 4, 1.0f);

        assertFalse(ring.read(new short[4]));
        assertEquals(2, ring.available());
    }

    @Test
    void overflowDropsTheOldest() {
        AudioRing ring = new AudioRing(4);
        ring.write(pcm(1, 2, 3), 6, 1.0f);
        ring.write(pcm(4, 5, 6), 6, 1.0f);

        short[] out = new short[4];
        assertTrue(ring.read(out));
        assertArrayEquals(new short[]{3, 4, 5, 6}, out);
    }

    @Test
    void aChunkLargerThanTheRingKeepsItsEnd() {
        AudioRing ring = new AudioRing(2);
        ring.write(pcm(1, 2, 3, 4, 5), 10, 1.0f);

        short[] out = new short[2];
        assertTrue(ring.read(out));
        assertArrayEquals(new short[]{4, 5}, out);
    }

    @Test
    void gainScalesAndClips() {
        AudioRing ring = new AudioRing(4);
        ring.write(pcm(100, -100, 30000, -30000), 8, 2.0f);

        short[] out = new short[4];
        assertTrue(ring.read(out));
        assertArrayEquals(new short[]{200, -200, Short.MAX_VALUE, Short.MIN_VALUE}, out);
    }

    @Test
    void anOddByteIsIgnored() {
        AudioRing ring = new AudioRing(4);
        ring.write(new byte[]{1, 0, 2}, 3, 1.0f);

        assertEquals(1, ring.available());
    }
}
