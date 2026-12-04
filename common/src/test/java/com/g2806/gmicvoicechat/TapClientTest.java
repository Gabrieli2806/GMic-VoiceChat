package com.g2806.gmicvoicechat;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The bytes here are the ones GMic's own tests pin on the C# side
 * (LocalAudioTapTests), so the two ends are checked against the same wire.
 */
class TapClientTest {

    private static final byte[] HEADER = {
            'G', 'M', 'I', 'C', 1, 1, 0, 0,
            (byte) 0x80, (byte) 0xBB, 0, 0, 0, 0, 0, 0
    };

    @Test
    void headerOfGMicIsAccepted() throws IOException {
        TapProtocol.checkHeader(HEADER);
    }

    @Test
    void anotherProgramOnThePortIsRefused() {
        byte[] other = HEADER.clone();
        other[0] = 'H';
        assertThrows(IOException.class, () -> TapProtocol.checkHeader(other));
    }

    @Test
    void aNewerVersionIsRefused() {
        byte[] newer = HEADER.clone();
        newer[4] = 2;
        assertThrows(IOException.class, () -> TapProtocol.checkHeader(newer));
    }

    @Test
    void microphoneReceivesFramesFromTheTap() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            GMicHub hub = appHub(server.getLocalPort());
            GMicMicrophone microphone = new GMicMicrophone(hub);
            microphone.open();
            microphone.start();

            CountDownLatch sent = new CountDownLatch(1);
            Thread feeder = new Thread(() -> {
                try (Socket client = server.accept()) {
                    OutputStream out = client.getOutputStream();
                    out.write(HEADER);
                    out.write(new byte[]{'S', 1, 0, 1});
                    // An unknown kind, which a reader must skip.
                    out.write(new byte[]{'Z', 2, 0, 9, 9});

                    byte[] audio = new byte[3 + 1920];
                    audio[0] = 'A';
                    audio[1] = (byte) 1920;
                    audio[2] = (byte) (1920 >> 8);
                    for (int i = 0; i < 960; i++) {
                        audio[3 + i * 2] = (byte) i;
                        audio[3 + i * 2 + 1] = (byte) (i >> 8);
                    }
                    out.write(audio);
                    out.flush();
                    sent.countDown();
                    Thread.sleep(500);
                } catch (Exception ignored) {
                }
            });
            feeder.start();

            assertTrue(sent.await(5, TimeUnit.SECONDS));
            long until = System.currentTimeMillis() + 5000;
            while (microphone.available() < GMicMicrophone.FRAME_SIZE && System.currentTimeMillis() < until) {
                Thread.sleep(10);
            }

            assertTrue(microphone.isReceiving());
            short[] frame = microphone.read();
            short[] expected = new short[960];
            for (int i = 0; i < 960; i++) {
                expected[i] = (short) i;
            }
            assertArrayEquals(expected, frame);

            microphone.close();
            assertFalse(microphone.isOpen());
            hub.stop();
        }
    }

    @Test
    void audioBeforeStartIsNotKept() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            GMicHub hub = appHub(server.getLocalPort());
            GMicMicrophone microphone = new GMicMicrophone(hub);
            microphone.open();

            try (Socket client = server.accept()) {
                OutputStream out = client.getOutputStream();
                out.write(HEADER);
                byte[] audio = new byte[3 + 1920];
                audio[0] = 'A';
                audio[1] = (byte) 1920;
                audio[2] = (byte) (1920 >> 8);
                out.write(audio);
                out.flush();
                Thread.sleep(300);
            }

            assertTrue(microphone.available() == 0);
            microphone.close();
            hub.stop();
        }
    }

    @Test
    void aClosedGMicLeavesTheMicrophoneOpenAndSilent() throws Exception {
        int freePort;
        try (ServerSocket probe = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            freePort = probe.getLocalPort();
        }

        GMicHub hub = appHub(freePort);
        GMicMicrophone microphone = new GMicMicrophone(hub);
        microphone.open();
        microphone.start();
        Thread.sleep(300);

        assertTrue(microphone.isOpen());
        assertFalse(microphone.isReceiving());
        assertTrue(microphone.available() == 0);
        microphone.close();
        hub.stop();
    }

    /** A hub that only reads the GMic app's tap, on the given port. */
    private static GMicHub appHub(int port) {
        GMicConfig config = new GMicConfig();
        config.mode = "app";
        config.port = port;
        GMicHub hub = new GMicHub(config);
        hub.start();
        return hub;
    }
}
