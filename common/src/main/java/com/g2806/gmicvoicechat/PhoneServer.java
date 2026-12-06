package com.g2806.gmicvoicechat;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Lets the GMic phone app connect straight to the game, with no GMic app on
 * the PC. It speaks the phone side of GMic's Wi-Fi protocol
 * ({@code docs/PROTOCOL.md} in the GMic repository): a WebSocket for control,
 * UDP for audio, and a broadcast beacon so the phone finds it.
 *
 * It uses its own ports, not GMic Windows' 19800, so both can run on the same
 * PC and the phone lists them as two hosts. Audio is always negotiated as
 * PCM: the protocol lets the receiving side choose, and that keeps an Opus
 * decoder out of the mod.
 */
final class PhoneServer {

    /** What the server needs from the rest of the mod. */
    interface Host {
        /** 48 kHz mono 16-bit PCM from the phone. */
        void phoneAudio(byte[] pcm, int length);

        boolean isTrusted(String deviceId);

        /**
         * Asks the player; blocks until answered or timed out. {@code request} identifies
         * this ask, so a phone that leaves while waiting can withdraw it.
         */
        boolean approve(Object request, String deviceId, String deviceName);

        /** The phone behind {@code request} disconnected before the player answered. */
        void approvalAbandoned(Object request);

        void phoneConnected(String deviceName);

        void phoneDisconnected();
    }

    private static final int DISCOVERY_PORT = 19801;

    /** Connections that have not been accepted yet; more are closed at once. */
    private static final int MAX_WAITING_CONNECTIONS = 4;

    /** Time a new connection has to say who it is. */
    private static final int AUTH_TIMEOUT_MS = 10_000;

    private final java.util.concurrent.atomic.AtomicInteger waitingConnections = new java.util.concurrent.atomic.AtomicInteger();
    private static final Gson GSON = new Gson();

    private final int controlPort;
    private final boolean discoverable;
    private final Host host;
    private volatile boolean running;
    private ServerSocket server;
    private DatagramSocket audioSocket;
    private volatile WebSocketConnection activeClient;
    private volatile InetAddress audioSource;
    private volatile PcmConverter converter;
    private volatile String phoneName;

    PhoneServer(int controlPort, boolean discoverable, Host host) {
        this.controlPort = controlPort;
        this.discoverable = discoverable;
        this.host = host;
    }

    int audioPort() {
        return controlPort + 2;
    }

    /** The phone connected right now, or null. */
    String phoneName() {
        return phoneName;
    }

    boolean isStreaming() {
        return converter != null;
    }

    /** Opens the ports. Throws when another program holds them. */
    void start() throws IOException {
        server = new ServerSocket(controlPort);
        try {
            audioSocket = new DatagramSocket(audioPort());
        } catch (SocketException e) {
            server.close();
            throw e;
        }
        running = true;

        daemon("GMic phone server", this::acceptLoop);
        daemon("GMic phone audio", this::audioLoop);
        if (discoverable) {
            daemon("GMic discovery", this::beaconLoop);
        }
    }

    void stop() {
        running = false;
        try {
            if (server != null) server.close();
        } catch (IOException ignored) {
        }
        if (audioSocket != null) audioSocket.close();
        WebSocketConnection client = activeClient;
        if (client != null) client.close();
    }

    private static void daemon(String name, Runnable body) {
        Thread thread = new Thread(body, name);
        thread.setDaemon(true);
        thread.start();
    }

    private void acceptLoop() {
        while (running) {
            Socket socket;
            try {
                socket = server.accept();
            } catch (IOException e) {
                return;
            }
            // Only devices on this PC's own networks: a PC with a public IPv6 address, or a
            // firewall rule that allows public networks, would otherwise be reachable from outside.
            if (!isLocal(socket.getInetAddress()) || waitingConnections.incrementAndGet() > MAX_WAITING_CONNECTIONS) {
                if (isLocal(socket.getInetAddress())) waitingConnections.decrementAndGet();
                closeQuietly(socket);
                continue;
            }
            daemon("GMic phone", () -> serve(socket));
        }
    }

    /** Takes a connection off the waiting count once, whichever way it stops waiting. */
    private void uncount(java.util.concurrent.atomic.AtomicBoolean counted) {
        if (counted.compareAndSet(true, false)) {
            waitingConnections.decrementAndGet();
        }
    }

    static boolean isLocal(InetAddress address) {
        return address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress();
    }

    private void serve(Socket socket) {
        WebSocketConnection connection = null;
        java.util.concurrent.atomic.AtomicBoolean counted = new java.util.concurrent.atomic.AtomicBoolean(true);
        try {
            socket.setTcpNoDelay(true);
            socket.setSoTimeout(AUTH_TIMEOUT_MS);
            connection = new WebSocketConnection(socket);
            connection.handshake();

            JsonObject auth = parse(connection.readText());
            // The phone pings every 15 s, so a minute of silence is a dead link.
            socket.setSoTimeout(60_000);
            if (auth == null || !"auth".equals(text(auth, "type"))) {
                return;
            }
            String deviceId = text(auth, "deviceId");
            String name = text(auth, "deviceName");
            if (deviceId == null || deviceId.isEmpty()) {
                send(connection, "authResult", "denied");
                return;
            }
            String deviceName = name == null || name.isEmpty() ? "Unknown" : name;

            if (host.isTrusted(deviceId)) {
                uncount(counted);
                accept(connection, deviceName);
            } else {
                send(connection, "authResult", "pending");
                // The player answers in the game, which can take a while. The
                // wait happens on its own thread so this one keeps answering
                // the phone's pings; without that the phone gives up.
                WebSocketConnection waiting = connection;
                daemon("GMic phone approval", () -> {
                    try {
                        if (host.approve(waiting, deviceId, deviceName)) {
                            accept(waiting, deviceName);
                            uncount(counted);
                        } else {
                            send(waiting, "authResult", "denied");
                            waiting.close();
                        }
                    } catch (IOException e) {
                        waiting.close();
                    }
                });
            }

            String message;
            while (running && (message = connection.readText()) != null) {
                // Until it is accepted, a phone gets its pings answered and nothing else.
                if (activeClient == connection) {
                    handle(connection, socket.getInetAddress(), parse(message));
                }
            }
        } catch (IOException | RuntimeException e) {
            // A dropped link or a malformed message ends this phone's session, nothing more.
        } finally {
            uncount(counted);
            if (connection != null) {
                connection.close();
                // A phone that leaves while the player is being asked withdraws the question,
                // so a late [Accept] cannot trust a device that is gone.
                host.approvalAbandoned(connection);
            } else {
                closeQuietly(socket);
            }
            released(connection);
        }
    }

    /** Makes this phone the one in use. A phone already connected is replaced. */
    private synchronized void accept(WebSocketConnection connection, String deviceName) throws IOException {
        if (connection.isClosed()) {
            throw new IOException("The phone left before it was accepted");
        }
        WebSocketConnection previous = activeClient;
        activeClient = connection;
        if (previous != null && previous != connection) previous.close();
        stopAudio();
        phoneName = deviceName;
        try {
            send(connection, "authResult", "ok");
        } catch (IOException e) {
            // Gone at the last moment: nothing must stay shown as connected.
            activeClient = null;
            phoneName = null;
            throw e;
        }
        host.phoneConnected(deviceName);
    }

    private synchronized void released(WebSocketConnection connection) {
        if (connection != null && activeClient == connection) {
            activeClient = null;
            phoneName = null;
            stopAudio();
            host.phoneDisconnected();
        }
    }

    private void handle(WebSocketConnection connection, InetAddress remote, JsonObject message) throws IOException {
        if (message == null) {
            return;
        }
        String type = text(message, "type");
        if (type == null) {
            return;
        }

        switch (type) {
            case "startAudio":
            case "qualityChange": {
                JsonObject format = parse(text(message, "payload"));
                int sampleRate = number(format, "sampleRate", 44100);
                int channels = number(format, "channels", 1);
                int bits = number(format, "bitsPerSample", 16);
                int frameMs = number(format, "frameSizeMs", 20);
                // The same limits GMic Windows applies; anything else is ignored.
                if (sampleRate < 8000 || sampleRate > 192000 || channels < 1 || channels > 2
                        || (bits != 8 && bits != 16) || frameMs < 5 || frameMs > 100) {
                    return;
                }

                converter = new PcmConverter(sampleRate, channels, bits);
                audioSource = remote;

                JsonObject ready = new JsonObject();
                ready.addProperty("udpPort", audioPort());
                ready.addProperty("codec", "pcm");
                send(connection, "audioReady", GSON.toJson(ready));
                break;
            }
            case "stopAudio":
                stopAudio();
                break;
            case "ping":
                send(connection, "pong", null);
                break;
            default:
                // latencyReport and anything newer: nothing to do.
                break;
        }
    }

    private void stopAudio() {
        converter = null;
        audioSource = null;
    }

    private void audioLoop() {
        byte[] buffer = new byte[65535];
        DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
        long lastSequence = -1;
        PcmConverter lastConverter = null;

        while (running) {
            try {
                packet.setLength(buffer.length);
                audioSocket.receive(packet);
            } catch (IOException e) {
                return;
            }

            PcmConverter current = converter;
            InetAddress source = audioSource;
            // Only the phone that negotiated the stream may send audio.
            if (current == null || source == null || !source.equals(packet.getAddress()) || packet.getLength() <= 8) {
                continue;
            }
            if (current != lastConverter) {
                lastConverter = current;
                lastSequence = -1;
            }

            // Header: sequence and timestamp, 4 bytes each, little endian.
            long sequence = (buffer[0] & 0xFFL) | (buffer[1] & 0xFFL) << 8 | (buffer[2] & 0xFFL) << 16 | (buffer[3] & 0xFFL) << 24;
            if (lastSequence >= 0) {
                long ahead = (sequence - lastSequence) & 0xFFFFFFFFL;
                // A packet that arrives after a later one is dropped rather than played out of order.
                if (ahead == 0 || ahead > 0x7FFFFFFFL) {
                    continue;
                }
            }
            lastSequence = sequence;

            current.convert(buffer, 8, packet.getLength() - 8);
            if (current.length() > 0) {
                host.phoneAudio(current.output(), current.length());
            }
        }
    }

    private void beaconLoop() {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setBroadcast(true);
            String hostname;
            try {
                hostname = InetAddress.getLocalHost().getHostName();
            } catch (IOException e) {
                hostname = "PC";
            }

            while (running) {
                for (InterfaceAddress address : broadcastAddresses()) {
                    JsonObject beacon = new JsonObject();
                    beacon.addProperty("app", "GMic");
                    beacon.addProperty("hostname", hostname + " (Minecraft)");
                    beacon.addProperty("ip", address.getAddress().getHostAddress());
                    beacon.addProperty("port", controlPort);
                    beacon.addProperty("version", "1.0.0");
                    byte[] data = GSON.toJson(beacon).getBytes(StandardCharsets.UTF_8);
                    try {
                        socket.send(new DatagramPacket(data, data.length, address.getBroadcast(), DISCOVERY_PORT));
                    } catch (IOException ignored) {
                        // One interface that cannot broadcast does not stop the others.
                    }
                }
                TimeUnit.SECONDS.sleep(2);
            }
        } catch (IOException | InterruptedException e) {
            // Discovery is a convenience; the phone can still connect by address.
        }
    }

    /** Every IPv4 address of this PC that has a broadcast address, with it. */
    private static List<InterfaceAddress> broadcastAddresses() {
        List<InterfaceAddress> result = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface network = interfaces.nextElement();
                if (!network.isUp() || network.isLoopback()) {
                    continue;
                }
                for (InterfaceAddress address : network.getInterfaceAddresses()) {
                    if (address.getAddress() instanceof Inet4Address && address.getBroadcast() != null) {
                        result.add(address);
                    }
                }
            }
        } catch (SocketException ignored) {
        }
        return result;
    }

    private static void send(WebSocketConnection connection, String type, String payload) throws IOException {
        JsonObject message = new JsonObject();
        message.addProperty("type", type);
        if (payload != null) {
            message.addProperty("payload", payload);
        }
        message.addProperty("timestamp", System.currentTimeMillis());
        connection.sendText(GSON.toJson(message));
    }

    private static JsonObject parse(String json) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return GSON.fromJson(json, JsonObject.class);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String text(JsonObject object, String key) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return null;
        }
        try {
            return object.get(key).getAsString();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int number(JsonObject object, String key, int fallback) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return fallback;
        }
        try {
            return object.get(key).getAsInt();
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}
