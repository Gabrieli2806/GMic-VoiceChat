package com.g2806.gmicvoicechat;

import java.io.IOException;

/**
 * The GMic Windows app's local audio tap, as this mod reads it. The contract
 * is {@code docs/LOCAL-AUDIO-TAP.md} in the GMic repository and its C# side is
 * {@code LocalAudioTapProtocol.cs}; the three change together.
 */
public final class TapProtocol {

    public static final int DEFAULT_PORT = 19825;
    public static final int VERSION = 1;
    public static final int SAMPLE_RATE = 48000;
    public static final int HEADER_LENGTH = 16;

    public static final int KIND_AUDIO = 'A';
    public static final int KIND_STATE = 'S';
    public static final int STATE_STREAMING = 0x01;

    private TapProtocol() {
    }

    /** Checks the 16 bytes GMic sends first. Anything else is not GMic, or a version this mod does not know. */
    public static void checkHeader(byte[] header) throws IOException {
        if (header.length < HEADER_LENGTH
                || header[0] != 'G' || header[1] != 'M' || header[2] != 'I' || header[3] != 'C') {
            throw new IOException("The program on the GMic port is not GMic");
        }
        if (header[4] != VERSION) {
            throw new IOException("GMic speaks version " + (header[4] & 0xFF) + " of the audio tap; this mod knows " + VERSION);
        }

        int channels = header[5] & 0xFF;
        int rate = (header[8] & 0xFF) | (header[9] & 0xFF) << 8 | (header[10] & 0xFF) << 16 | (header[11] & 0xFF) << 24;
        if (channels != 1 || rate != SAMPLE_RATE) {
            throw new IOException("Unexpected audio format from GMic: " + rate + " Hz, " + channels + " channels");
        }
    }
}
