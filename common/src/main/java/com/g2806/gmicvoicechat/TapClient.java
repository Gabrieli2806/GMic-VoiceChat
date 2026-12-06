package com.g2806.gmicvoicechat;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * Reads the audio tap of the GMic app on this PC, on its own thread, and
 * keeps trying while GMic is closed or the tap is turned off there.
 */
public final class TapClient {

    /** Receives each chunk of 16-bit little-endian mono PCM, on the client's thread. */
    public interface Sink {
        void audio(byte[] pcm, int length);
    }

    /**
     * 127.0.0.1, spelled out. GMic listens on the IPv4 loopback only, and
     * {@code InetAddress.getLoopbackAddress()} is ::1 on a JVM told to prefer
     * IPv6, which some loaders do: the connection was then refused. Built
     * from bytes, so no name lookup is involved either.
     */
    private static final InetAddress LOOPBACK = ipv4Loopback();

    private static final int CONNECT_TIMEOUT_MS = 1000;
    private static final long RETRY_MS = 2000;

    private final int port;
    private final Sink sink;
    private final Thread thread;
    private volatile boolean running = true;
    private volatile boolean connected;
    private volatile boolean streaming;
    private volatile Socket socket;
    private boolean reportedFailure;

    private static InetAddress ipv4Loopback() {
        try {
            return InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
        } catch (java.net.UnknownHostException e) {
            // Cannot happen for a four-byte address.
            throw new IllegalStateException(e);
        }
    }

    public TapClient(int port, Sink sink) {
        this.port = port;
        this.sink = sink;
        thread = new Thread(this::run, "GMic audio tap");
        thread.setDaemon(true);
    }

    public void start() {
        thread.start();
    }

    /** True while connected to GMic. */
    public boolean isConnected() {
        return connected;
    }

    /** True while GMic says a phone is streaming. */
    public boolean isStreaming() {
        return connected && streaming;
    }

    public void stop() {
        running = false;
        Socket open = socket;
        if (open != null) {
            try {
                open.close();
            } catch (IOException ignored) {
            }
        }
        thread.interrupt();
    }

    private void run() {
        byte[] payload = new byte[65536];

        while (running) {
            try (Socket open = new Socket()) {
                socket = open;
                open.connect(new InetSocketAddress(LOOPBACK, port), CONNECT_TIMEOUT_MS);
                open.setTcpNoDelay(true);

                DataInputStream in = new DataInputStream(open.getInputStream());
                byte[] header = new byte[TapProtocol.HEADER_LENGTH];
                in.readFully(header);
                TapProtocol.checkHeader(header);

                connected = true;
                reportedFailure = false;
                GMicVoiceChat.LOGGER.info("Connected to GMic.");

                while (running) {
                    int kind = in.read();
                    if (kind < 0) {
                        throw new EOFException();
                    }
                    int length = in.readUnsignedByte() | in.readUnsignedByte() << 8;
                    in.readFully(payload, 0, length);

                    if (kind == TapProtocol.KIND_AUDIO) {
                        sink.audio(payload, length);
                    } else if (kind == TapProtocol.KIND_STATE && length >= 1) {
                        streaming = (payload[0] & TapProtocol.STATE_STREAMING) != 0;
                    }
                    // Any other kind is from a newer GMic: skipped, as the contract asks.
                }
            } catch (IOException e) {
                if (running && connected) {
                    GMicVoiceChat.LOGGER.info("Lost the connection to GMic; trying again.");
                } else if (running && !reportedFailure) {
                    // Said once, not every two seconds.
                    reportedFailure = true;
                    GMicVoiceChat.LOGGER.info("GMic is not reachable on port {} ({}). Open GMic on this PC and turn on "
                            + "\"Other compatible apps\" in its settings (Extra compatibility); the mod keeps trying.", port, e.getMessage());
                }
            } finally {
                connected = false;
                streaming = false;
                socket = null;
            }

            if (!running) {
                break;
            }
            try {
                Thread.sleep(RETRY_MS);
            } catch (InterruptedException e) {
                break;
            }
        }
    }
}
