package com.g2806.gmicvoicechat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Settings, read from {@code config/gmic_voicechat.json}. The file is written
 * with the defaults the first time, so there is something to edit.
 */
public final class GMicConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Offer the GMic microphone at all. */
    public boolean enabled = true;

    /**
     * Where the phone's audio comes from: "app" (the GMic app on this PC),
     * "standalone" (the phone connects straight to the game) or "auto" (both;
     * the GMic app wins while it is streaming).
     */
    public String mode = "auto";

    /** Port of the GMic Windows app's local audio tap. */
    public int port = TapProtocol.DEFAULT_PORT;

    /**
     * Port the phone connects to in standalone mode; its audio uses the port
     * two above. Not GMic Windows' own 19800, so both can run on one PC.
     */
    public int standalonePort = 19830;

    /** Announce the game on the local network so the phone app lists it. */
    public boolean discoverable = true;

    /** Phones accepted with /gmic allow, by the id each phone app sends. */
    public List<String> trustedDevices = new ArrayList<>();

    /**
     * Use GMic by itself when the PC has no microphone and Simple Voice Chat
     * is set to the default device. Without this the voice chat would stop
     * with "no microphone" before the phone could be chosen.
     */
    public boolean useWhenNoMicrophone = true;

    /** Volume applied to the phone's audio, 1.0 = unchanged. */
    public double gain = 1.0;

    /**
     * Most audio kept waiting, in milliseconds. Older audio is dropped past
     * this, which bounds the delay after a hiccup.
     */
    public int maxBufferMs = 200;

    /** Where this config was read from; null for one built in code. */
    private transient Path file;

    public static GMicConfig load(Path file) {
        GMicConfig loaded = null;
        if (Files.isRegularFile(file)) {
            try {
                loaded = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), GMicConfig.class);
            } catch (Exception e) {
                // A broken file is left alone for the user to fix; the defaults carry this run.
                // No path is kept either, so nothing this run can overwrite it.
                GMicVoiceChat.LOGGER.warn("Could not read {}; using the defaults for now.", file, e);
                return new GMicConfig();
            }
        }

        boolean created = loaded == null;
        if (created) {
            loaded = new GMicConfig();
        }
        if (loaded.trustedDevices == null) {
            loaded.trustedDevices = new ArrayList<>();
        }
        loaded.file = file;
        if (created) {
            loaded.save();
        }
        return loaded;
    }

    /** Writes the settings back, through a temporary file so a crash cannot leave half of one. */
    public synchronized void save() {
        if (file == null) {
            return;
        }
        try {
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temporary, GSON.toJson(this), StandardCharsets.UTF_8);
            Files.move(temporary, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            GMicVoiceChat.LOGGER.warn("Could not write {}.", file, e);
        }
    }

    /** The mode in effect: "auto", "standalone" or "app". */
    public String modeValue() {
        return normalizedMode();
    }

    private String normalizedMode() {
        // A system property wins, which is how the self-test picks one way in.
        String value = System.getProperty("gmicvoicechat.mode", mode);
        value = value == null ? "auto" : value.trim().toLowerCase(Locale.ROOT);
        return value.equals("app") || value.equals("standalone") ? value : "auto";
    }

    public boolean usesApp() {
        return !normalizedMode().equals("standalone");
    }

    public boolean usesStandalone() {
        return !normalizedMode().equals("app");
    }

    public int standalonePort() {
        Integer override = Integer.getInteger("gmicvoicechat.standalonePort");
        int value = override != null ? override : standalonePort;
        // The audio port is two above, so it has to fit as well.
        return value > 0 && value < 65534 ? value : 19830;
    }

    public synchronized boolean isTrusted(String deviceId) {
        return deviceId != null && trustedDevices.contains(deviceId);
    }

    public synchronized void trust(String deviceId) {
        if (deviceId != null && !deviceId.isEmpty() && !trustedDevices.contains(deviceId)) {
            trustedDevices.add(deviceId);
            save();
        }
    }

    public synchronized int forgetAll() {
        int count = trustedDevices.size();
        if (count > 0) {
            trustedDevices.clear();
            save();
        }
        return count;
    }

    /** The port in use: a system property wins, which is how the self-test points at a stand-in. */
    public int port() {
        Integer override = Integer.getInteger("gmicvoicechat.port");
        int value = override != null ? override : port;
        return value > 0 && value < 65536 ? value : TapProtocol.DEFAULT_PORT;
    }

    public float gain() {
        return (float) Math.max(0.0, Math.min(4.0, gain));
    }

    public int maxBufferSamples() {
        int ms = Math.max(60, Math.min(2000, maxBufferMs));
        return ms * TapProtocol.SAMPLE_RATE / 1000;
    }
}
