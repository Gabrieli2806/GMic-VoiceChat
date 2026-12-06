package com.g2806.gmicvoicechat;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/**
 * The server end of one WebSocket connection, as much of RFC 6455 as the
 * GMic phone app uses: the opening handshake, text messages, ping and pong,
 * and close. Minecraft ships no WebSocket server, and this is small enough
 * not to bring a library for.
 */
final class WebSocketConnection {

    /** Largest message accepted. Control messages are a few hundred bytes. */
    private static final int MAX_MESSAGE = 64 * 1024;
    private static final int MAX_REQUEST = 8 * 1024;
    private static final String GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

    private final Socket socket;
    private final DataInputStream in;
    private final OutputStream out;

    WebSocketConnection(Socket socket) throws IOException {
        this.socket = socket;
        in = new DataInputStream(socket.getInputStream());
        out = socket.getOutputStream();
    }

    /** Reads the HTTP upgrade request and answers it. Throws when it is not a WebSocket request. */
    void handshake() throws IOException {
        ByteArrayOutputStream request = new ByteArrayOutputStream();
        int window = 0;
        // The request ends with an empty line: CR LF CR LF.
        while (window != 0x0D0A0D0A) {
            int value = in.read();
            if (value < 0) {
                throw new EOFException();
            }
            request.write(value);
            if (request.size() > MAX_REQUEST) {
                throw new IOException("Request too large");
            }
            window = (window << 8) | value;
        }

        String key = null;
        for (String line : request.toString(StandardCharsets.ISO_8859_1).split("\r\n")) {
            int colon = line.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String name = line.substring(0, colon).trim();
            if (name.equalsIgnoreCase("Sec-WebSocket-Key")) {
                key = line.substring(colon + 1).trim();
            } else if (name.equalsIgnoreCase("Origin")) {
                // Browsers always send Origin and the GMic app never does: without this check any
                // web page the player opens could knock on the game and fill the chat with requests.
                throw new IOException("Browser connections are not accepted");
            }
        }
        if (key == null || key.isEmpty()) {
            throw new IOException("Not a WebSocket request");
        }

        String accept;
        try {
            accept = Base64.getEncoder().encodeToString(
                    MessageDigest.getInstance("SHA-1").digest((key + GUID).getBytes(StandardCharsets.ISO_8859_1)));
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }

        out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                + "Sec-WebSocket-Accept: " + accept + "\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
        out.flush();
    }

    /**
     * The next text message, or null when the peer closed. Pings are answered
     * and other control frames skipped along the way.
     */
    String readText() throws IOException {
        ByteArrayOutputStream message = new ByteArrayOutputStream();
        while (true) {
            int first = in.read();
            if (first < 0) {
                return null;
            }
            int second = in.readUnsignedByte();
            boolean fin = (first & 0x80) != 0;
            int opcode = first & 0x0F;
            boolean masked = (second & 0x80) != 0;

            long length = second & 0x7F;
            if (length == 126) {
                length = in.readUnsignedShort();
            } else if (length == 127) {
                length = in.readLong();
            }
            if (length < 0 || length > MAX_MESSAGE || message.size() + length > MAX_MESSAGE) {
                throw new IOException("Message too large");
            }
            // A client must mask what it sends; an unmasked frame is not a real client.
            if (!masked) {
                throw new IOException("Unmasked frame from client");
            }

            byte[] mask = new byte[4];
            in.readFully(mask);
            byte[] payload = new byte[(int) length];
            in.readFully(payload);
            for (int i = 0; i < payload.length; i++) {
                payload[i] ^= mask[i & 3];
            }

            switch (opcode) {
                case 0x8: // close
                    try {
                        writeFrame(0x8, new byte[0]);
                    } catch (IOException ignored) {
                    }
                    return null;
                case 0x9: // ping
                    writeFrame(0xA, payload);
                    break;
                case 0xA: // pong
                    break;
                case 0x0: // continuation
                case 0x1: // text
                    message.write(payload);
                    if (fin) {
                        return message.toString(StandardCharsets.UTF_8);
                    }
                    break;
                default:
                    // Binary is not part of the protocol: read and dropped.
                    if (fin) {
                        message.reset();
                    }
                    break;
            }
        }
    }

    void sendText(String text) throws IOException {
        writeFrame(0x1, text.getBytes(StandardCharsets.UTF_8));
    }

    private synchronized void writeFrame(int opcode, byte[] payload) throws IOException {
        ByteArrayOutputStream frame = new ByteArrayOutputStream(payload.length + 10);
        frame.write(0x80 | opcode);
        if (payload.length < 126) {
            frame.write(payload.length);
        } else if (payload.length <= 0xFFFF) {
            frame.write(126);
            frame.write(payload.length >> 8);
            frame.write(payload.length);
        } else {
            frame.write(127);
            for (int shift = 56; shift >= 0; shift -= 8) {
                frame.write((int) ((long) payload.length >> shift));
            }
        }
        frame.write(payload);
        out.write(frame.toByteArray());
        out.flush();
    }

    boolean isClosed() {
        return socket.isClosed();
    }

    void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}
