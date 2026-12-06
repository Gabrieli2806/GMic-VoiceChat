package com.g2806.gmicvoicechat;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Plays the phone: the messages are the ones in GMic's
 * docs/protocol-fixtures, sent over a real WebSocket and real UDP.
 */
class PhoneServerTest {

    private static final Gson GSON = new Gson();
    private static final String DEVICE = "a1b2c3d4-e5f6-7890-abcd-ef1234567890";

    private GMicHub hub;
    private WebSocket socket;
    private final LinkedBlockingQueue<String> received = new LinkedBlockingQueue<>();

    @AfterEach
    void tearDown() {
        if (socket != null) socket.abort();
        if (hub != null) hub.stop();
    }

    private int startHub(boolean trusted) throws Exception {
        int port;
        // Two free ports in a row: control, and audio two above.
        while (true) {
            try (ServerSocket probe = new ServerSocket(0)) {
                port = probe.getLocalPort();
            }
            if (port > 65000) continue;
            try (ServerSocket a = new ServerSocket(port); DatagramSocket b = new DatagramSocket(port + 2)) {
                break;
            } catch (Exception busy) {
                // Try another pair.
            }
        }

        GMicConfig config = new GMicConfig();
        config.mode = "standalone";
        config.standalonePort = port;
        config.discoverable = false;
        if (trusted) config.trustedDevices.add(DEVICE);
        hub = new GMicHub(config);
        hub.start();

        long until = System.currentTimeMillis() + 5000;
        while (hub.directState() != GMicHub.DirectState.WAITING && System.currentTimeMillis() < until) {
            Thread.sleep(20);
        }
        return port;
    }

    private void connect(int port) throws Exception {
        socket = HttpClient.newHttpClient().newWebSocketBuilder()
                .buildAsync(URI.create("ws://127.0.0.1:" + port + "/gmic/"), new WebSocket.Listener() {
                    private final StringBuilder text = new StringBuilder();

                    @Override
                    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                        text.append(data);
                        if (last) {
                            received.add(text.toString());
                            text.setLength(0);
                        }
                        webSocket.request(1);
                        return null;
                    }
                }).get(5, TimeUnit.SECONDS);
    }

    private void send(String type, String payload) throws Exception {
        JsonObject message = new JsonObject();
        message.addProperty("type", type);
        message.addProperty("deviceId", DEVICE);
        message.addProperty("deviceName", "Pixel 9 Pro");
        if (payload != null) message.addProperty("payload", payload);
        message.addProperty("timestamp", 1718000000000L);
        socket.sendText(GSON.toJson(message), true).get(5, TimeUnit.SECONDS);
    }

    private JsonObject next() throws Exception {
        String text = received.poll(5, TimeUnit.SECONDS);
        assertNotNull(text, "no reply from the server");
        return GSON.fromJson(text, JsonObject.class);
    }

    @Test
    void aTrustedPhoneStreamsAudioToTheMicrophone() throws Exception {
        int port = startHub(true);
        GMicMicrophone microphone = new GMicMicrophone(hub);
        microphone.open();
        microphone.start();

        connect(port);
        send("auth", null);
        JsonObject auth = next();
        assertEquals("authResult", auth.get("type").getAsString());
        assertEquals("ok", auth.get("payload").getAsString());

        // Asking for Opus still gets PCM: the receiver chooses, and the phone follows.
        send("startAudio", "{\"sampleRate\":48000,\"channels\":2,\"bitsPerSample\":16,\"frameSizeMs\":20,\"codec\":\"opus\"}");
        JsonObject ready = next();
        assertEquals("audioReady", ready.get("type").getAsString());
        JsonObject readyPayload = GSON.fromJson(ready.get("payload").getAsString(), JsonObject.class);
        assertEquals(port + 2, readyPayload.get("udpPort").getAsInt());
        assertEquals("pcm", readyPayload.get("codec").getAsString());

        try (DatagramSocket udp = new DatagramSocket()) {
            InetAddress loopback = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
            for (int sequence = 0; sequence < 3; sequence++) {
                // 20 ms of 48 kHz stereo, both channels at the same constant.
                ByteBuffer packet = ByteBuffer.allocate(8 + 960 * 4).order(ByteOrder.LITTLE_ENDIAN);
                packet.putInt(sequence).putInt(sequence * 20);
                for (int i = 0; i < 960; i++) {
                    packet.putShort((short) 1000).putShort((short) 3000);
                }
                udp.send(new DatagramPacket(packet.array(), packet.capacity(), loopback, port + 2));
            }
        }

        long until = System.currentTimeMillis() + 5000;
        while (microphone.available() < 2 * GMicMicrophone.FRAME_SIZE && System.currentTimeMillis() < until) {
            Thread.sleep(10);
        }
        assertTrue(microphone.isReceiving());
        assertEquals(GMicHub.DirectState.STREAMING, hub.directState());
        assertEquals("Pixel 9 Pro", hub.directPhoneName());
        assertTrue(hub.level() > 0.05f);

        microphone.read();
        short[] frame = microphone.read();
        // Stereo 1000 and 3000 average to 2000 in mono.
        short[] expected = new short[GMicMicrophone.FRAME_SIZE];
        java.util.Arrays.fill(expected, (short) 2000);
        assertArrayEquals(expected, frame);

        send("ping", null);
        assertEquals("pong", next().get("type").getAsString());
        microphone.close();
    }

    @Test
    void anUnknownPhoneWaitsUntilThePlayerAllowsIt() throws Exception {
        int port = startHub(false);
        connect(port);
        send("auth", null);

        assertEquals("pending", next().get("payload").getAsString());
        long until = System.currentTimeMillis() + 5000;
        while (hub.pendingPhoneName() == null && System.currentTimeMillis() < until) {
            Thread.sleep(20);
        }

        assertEquals("Pixel 9 Pro", hub.pendingPhoneName());
        assertTrue(hub.answerApproval(true));
        assertEquals("ok", next().get("payload").getAsString());
        assertTrue(hub.config().isTrusted(DEVICE));
    }

    @Test
    void aRefusedPhoneIsDeniedAndNotRemembered() throws Exception {
        int port = startHub(false);
        connect(port);
        send("auth", null);

        assertEquals("pending", next().get("payload").getAsString());
        long until = System.currentTimeMillis() + 5000;
        while (hub.pendingPhoneName() == null && System.currentTimeMillis() < until) {
            Thread.sleep(20);
        }

        assertTrue(hub.answerApproval(false));
        assertEquals("denied", next().get("payload").getAsString());
        assertFalse(hub.config().isTrusted(DEVICE));
    }

    @Test
    void audioFromAnotherAddressOrBeforeStartIsIgnored() throws Exception {
        int port = startHub(true);
        GMicMicrophone microphone = new GMicMicrophone(hub);
        microphone.open();
        microphone.start();

        connect(port);
        send("auth", null);
        next();

        // No startAudio yet: nothing may come through.
        try (DatagramSocket udp = new DatagramSocket()) {
            byte[] packet = new byte[8 + 1920];
            udp.send(new DatagramPacket(packet, packet.length, InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), port + 2));
        }
        Thread.sleep(300);
        assertEquals(0, microphone.available());
        microphone.close();
    }

    @Test
    void aPhoneThatLeavesWhileWaitingCannotBeAcceptedLater() throws Exception {
        int port = startHub(false);
        connect(port);
        send("auth", null);
        assertEquals("pending", next().get("payload").getAsString());
        long until = System.currentTimeMillis() + 5000;
        while (hub.pendingPhoneName() == null && System.currentTimeMillis() < until) {
            Thread.sleep(20);
        }
        int number = hub.pendingApprovalNumber();
        assertTrue(number > 0);

        socket.abort();
        socket = null;
        until = System.currentTimeMillis() + 5000;
        while (hub.pendingApprovalNumber() != 0 && System.currentTimeMillis() < until) {
            Thread.sleep(20);
        }

        assertEquals(0, hub.pendingApprovalNumber());
        assertFalse(hub.answerApproval(true, number));
        assertFalse(hub.config().isTrusted(DEVICE));
    }

    @Test
    void aBrowserPageCannotConnect() throws Exception {
        int port = startHub(false);
        // The server opens its port on its own thread; give it a moment.
        java.net.Socket opened = null;
        for (int i = 0; i < 50 && opened == null; i++) {
            try {
                opened = new java.net.Socket("127.0.0.1", port);
            } catch (java.net.ConnectException notYet) {
                Thread.sleep(50);
            }
        }
        assertNotNull(opened);
        try (java.net.Socket raw = opened) {
            raw.setSoTimeout(5000);
            raw.getOutputStream().write(String.join("\r\n", "GET /gmic/ HTTP/1.1", "Host: 127.0.0.1", "Upgrade: websocket",
                    "Connection: Upgrade", "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==", "Sec-WebSocket-Version: 13",
                    "Origin: https://example.com", "", "").getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
            // Closed without the 101 answer.
            assertEquals(-1, raw.getInputStream().read());
        }
    }
}
