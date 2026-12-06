package com.g2806.gmicvoicechat;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Where the phone's audio comes together. There are two ways in, and which
 * are used is the {@code mode} setting:
 *
 * <ul>
 * <li><b>app</b>: the GMic app on this PC receives the phone (Wi-Fi,
 * Bluetooth or cable, with its own pairing and settings) and the mod reads
 * its local audio tap.</li>
 * <li><b>standalone</b>: the phone connects straight to the game over
 * Wi-Fi; no GMic app on the PC.</li>
 * <li><b>auto</b> (default): both. Audio from the GMic app wins while it is
 * streaming, so the two never mix.</li>
 * </ul>
 *
 * The hub runs for the whole game session, so the phone can connect before
 * Simple Voice Chat opens the microphone. Audio that arrives while no
 * microphone is listening is dropped.
 *
 * It knows nothing about Minecraft: it reports states and translation keys,
 * and the client side turns them into text.
 */
public final class GMicHub implements PhoneServer.Host {

    /** Tells the player something. Set by the client; until then only the log hears it. */
    public interface Notifier {
        /** A translation key under {@code gmic_voicechat.}, with its arguments. */
        void show(String key, String... args);
    }

    /** The GMic Windows app, as this mod sees it. */
    public enum AppState { OFF, NOT_FOUND, CONNECTED, STREAMING }

    /** The phone connecting straight to the game. */
    public enum DirectState { OFF, PORT_BUSY, WAITING, CONNECTED, STREAMING }

    private static final long APPROVAL_TIMEOUT_SECONDS = 120;
    private static final long PHONE_PORT_RETRY_MS = 15_000;

    /** The level meter falls to zero this long after the last audio. */
    private static final long LEVEL_HOLD_MS = 300;

    private final GMicConfig config;
    private volatile Notifier notifier = (key, args) -> { };
    private volatile TapClient.Sink listener;
    private volatile TapClient tap;
    private volatile PhoneServer phone;
    private volatile boolean running;
    private volatile boolean phonePortBusy;

    private volatile float level;
    private volatile long levelAt;

    private final Object approvalLock = new Object();
    private CompletableFuture<Boolean> pendingApproval;
    private String pendingDeviceName;
    private Object pendingRequest;
    // Numbers each ask, so a chat button answers the phone its line named and not a newer one.
    private int approvalNumber;

    public GMicHub(GMicConfig config) {
        this.config = config;
    }

    public GMicConfig config() {
        return config;
    }

    public void setNotifier(Notifier notifier) {
        this.notifier = notifier == null ? (key, args) -> { } : notifier;
    }

    /** Starts whichever sources the mode asks for. */
    public synchronized void start() {
        if (running || !config.enabled) {
            return;
        }
        running = true;
        phonePortBusy = false;

        if (config.usesApp()) {
            TapClient client = new TapClient(config.port(), this::tapAudio);
            tap = client;
            client.start();
        }
        if (config.usesStandalone()) {
            Thread thread = new Thread(this::keepPhoneServer, "GMic phone server start");
            thread.setDaemon(true);
            thread.start();
        }
    }

    public synchronized void stop() {
        running = false;
        TapClient client = tap;
        tap = null;
        if (client != null) {
            client.stop();
        }
        PhoneServer server = phone;
        phone = null;
        if (server != null) {
            server.stop();
        }
        answerApproval(false);
    }

    /** Applies a changed mode or discovery setting: both ways in start over. */
    public synchronized void restart() {
        GMicVoiceChat.LOGGER.info("Restarting the phone connections for the new settings.");
        if (Boolean.getBoolean("gmicvoicechat.traceRestart")) {
            GMicVoiceChat.LOGGER.info("restart called from", new Throwable());
        }
        stop();
        start();
    }

    /**
     * Opens the phone server, and keeps trying while its ports are taken:
     * a second copy of the game, for one, holds them until it closes.
     */
    private void keepPhoneServer() {
        boolean reported = false;
        while (running && phone == null) {
            PhoneServer server = new PhoneServer(config.standalonePort(), config.discoverable, this);
            try {
                server.start();
                // Checked and set under the same lock stop() holds, so a stop in between
                // cannot leave this server open with nobody to close it.
                synchronized (this) {
                    if (!running) {
                        server.stop();
                        return;
                    }
                    phone = server;
                }
                phonePortBusy = false;
                GMicVoiceChat.LOGGER.info("The GMic phone app can connect straight to the game on port {}.", config.standalonePort());
                return;
            } catch (IOException e) {
                phonePortBusy = true;
                if (!reported) {
                    reported = true;
                    GMicVoiceChat.LOGGER.info("Port {} is in use, so the phone cannot connect straight to the game "
                            + "yet ({}). The mod keeps trying.", config.standalonePort(), e.getMessage());
                }
            }
            try {
                Thread.sleep(PHONE_PORT_RETRY_MS);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    // ---- Audio ---------------------------------------------------------

    /** The microphone that wants the audio, or null when none is listening. */
    void setListener(TapClient.Sink sink) {
        listener = sink;
    }

    void clearListener(TapClient.Sink sink) {
        if (listener == sink) {
            listener = null;
        }
    }

    private void tapAudio(byte[] pcm, int length) {
        deliver(pcm, length);
    }

    @Override
    public void phoneAudio(byte[] pcm, int length) {
        // The GMic app wins while it is streaming: two phones at once would
        // otherwise be chopped into each other.
        TapClient app = tap;
        if (app != null && app.isStreaming()) {
            return;
        }
        deliver(pcm, length);
    }

    private void deliver(byte[] pcm, int length) {
        measure(pcm, length);
        TapClient.Sink sink = listener;
        if (sink != null) {
            sink.audio(pcm, length);
        }
    }

    /** Keeps the peak of the latest audio for the level meter, gain included. */
    private void measure(byte[] pcm, int length) {
        int peak = 0;
        for (int i = 0; i + 1 < length; i += 2) {
            int sample = (short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8));
            int magnitude = sample < 0 ? -sample : sample;
            if (magnitude > peak) {
                peak = magnitude;
            }
        }
        level = Math.min(1f, peak / 32768f * config.gain());
        levelAt = System.currentTimeMillis();
    }

    /** Peak of the phone's audio right now, 0 to 1. Zero once it stops. */
    public float level() {
        return System.currentTimeMillis() - levelAt > LEVEL_HOLD_MS ? 0f : level;
    }

    /** True while either way in is delivering a phone's audio. */
    public boolean isReceiving() {
        return appState() == AppState.STREAMING || directState() == DirectState.STREAMING;
    }

    // ---- State ---------------------------------------------------------

    public AppState appState() {
        TapClient app = tap;
        if (!running || app == null) {
            return AppState.OFF;
        }
        if (app.isStreaming()) {
            return AppState.STREAMING;
        }
        return app.isConnected() ? AppState.CONNECTED : AppState.NOT_FOUND;
    }

    public DirectState directState() {
        if (!running || !config.usesStandalone()) {
            return DirectState.OFF;
        }
        PhoneServer server = phone;
        if (server == null) {
            return phonePortBusy ? DirectState.PORT_BUSY : DirectState.WAITING;
        }
        if (server.phoneName() == null) {
            return DirectState.WAITING;
        }
        return server.isStreaming() ? DirectState.STREAMING : DirectState.CONNECTED;
    }

    /** The phone connected straight to the game, cleaned for display, or null. */
    public String directPhoneName() {
        PhoneServer server = phone;
        String name = server == null ? null : server.phoneName();
        return name == null ? null : clean(name);
    }

    /** The phone asking to connect, cleaned for display, or null when none is. */
    public String pendingPhoneName() {
        synchronized (approvalLock) {
            return pendingApproval == null ? null : clean(pendingDeviceName);
        }
    }

    /** This PC's addresses on the local networks, for a phone that does not find the game by itself. */
    public static List<String> lanAddresses() {
        List<String> result = new ArrayList<>();
        List<String> virtual = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface network = interfaces.nextElement();
                if (!network.isUp() || network.isLoopback() || network.isVirtual()) {
                    continue;
                }
                // Adapters of virtual machines and WSL are networks a phone is never on.
                boolean adapterOfVm = VIRTUAL_ADAPTER.matcher(network.getDisplayName() + " " + network.getName()).find();
                for (InterfaceAddress address : network.getInterfaceAddresses()) {
                    if (address.getAddress() instanceof Inet4Address && address.getBroadcast() != null) {
                        (adapterOfVm ? virtual : result).add(address.getAddress().getHostAddress());
                    }
                }
            }
        } catch (SocketException ignored) {
        }
        // Better a virtual address than none: the name test is only a guess.
        return result.isEmpty() ? virtual : result;
    }

    private static final java.util.regex.Pattern VIRTUAL_ADAPTER = java.util.regex.Pattern.compile(
            "vEthernet|Hyper-V|WSL|VirtualBox|VMware|Virtual|TAP-|Tailscale|ZeroTier|Bluetooth", java.util.regex.Pattern.CASE_INSENSITIVE);

    // ---- Pairing -------------------------------------------------------

    @Override
    public boolean isTrusted(String deviceId) {
        return config.isTrusted(deviceId);
    }

    @Override
    public boolean approve(Object request, String deviceId, String deviceName) {
        CompletableFuture<Boolean> answer = new CompletableFuture<>();
        int number;
        synchronized (approvalLock) {
            // A newer request replaces an unanswered one.
            if (pendingApproval != null) {
                pendingApproval.complete(false);
            }
            pendingApproval = answer;
            pendingDeviceName = deviceName;
            pendingRequest = request;
            number = ++approvalNumber;
        }
        // The chat line with [Accept] and [Refuse] is posted by the client once a world is
        // open (pendingApprovalNumber), so a phone that asks at the title screen is not missed.
        GMicVoiceChat.LOGGER.info("Phone \"{}\" asks to connect (request {}).", clean(deviceName), number);

        boolean approved;
        try {
            approved = answer.get(APPROVAL_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception e) {
            approved = false;
        }

        synchronized (approvalLock) {
            if (pendingApproval == answer) {
                pendingApproval = null;
                pendingDeviceName = null;
                pendingRequest = null;
            }
        }
        if (approved) {
            config.trust(deviceId);
        }
        return approved;
    }

    /** Answers the phone waiting for approval. False when none is waiting. */
    public boolean answerApproval(boolean allow) {
        return answerApproval(allow, 0);
    }

    /**
     * Answers ask number {@code number} (0: whichever is waiting). False when none is
     * waiting, or when that ask was replaced, withdrawn or already answered.
     */
    public boolean answerApproval(boolean allow, int number) {
        synchronized (approvalLock) {
            if (pendingApproval == null || (number != 0 && number != approvalNumber)) {
                return false;
            }
            pendingApproval.complete(allow);
            return true;
        }
    }

    /** The number of the ask waiting for the player, or 0 when none is. */
    public int pendingApprovalNumber() {
        synchronized (approvalLock) {
            return pendingApproval == null ? 0 : approvalNumber;
        }
    }

    @Override
    public void approvalAbandoned(Object request) {
        synchronized (approvalLock) {
            if (pendingApproval != null && pendingRequest == request) {
                pendingApproval.complete(false);
            }
        }
    }

    /** Forgets every accepted phone; returns how many there were. */
    public int forget() {
        return config.forgetAll();
    }

    @Override
    public void phoneConnected(String deviceName) {
        say("chat.connected", clean(deviceName));
    }

    @Override
    public void phoneDisconnected() {
        say("chat.disconnected");
    }

    private void say(String key, String... args) {
        GMicVoiceChat.LOGGER.info("{} {}", key, String.join(", ", args));
        try {
            notifier.show(key, args);
        } catch (Throwable t) {
            // The game's chat changed shape, or there is no world yet: the log has it.
        }
    }

    /** A device name is typed on the phone; keep it to one plain line before showing it. */
    static String clean(String name) {
        if (name == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < name.length() && out.length() < 40; i++) {
            char c = name.charAt(i);
            // Control and format characters (right-to-left overrides among them) could make a
            // name read as something else.
            boolean hidden = c < 0x20 || c == 0x7F || c == '§' || Character.getType(c) == Character.FORMAT;
            out.append(hidden ? ' ' : c);
        }
        return out.toString();
    }
}
