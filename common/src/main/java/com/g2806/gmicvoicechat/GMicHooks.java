package com.g2806.gmicvoicechat;

import de.maxhenkel.voicechat.voice.client.microphone.Microphone;
import de.maxhenkel.voicechat.voice.client.microphone.MicrophoneManager;

import java.util.ArrayList;
import java.util.List;

/**
 * What the mixin into Simple Voice Chat's {@code MicrophoneManager} calls.
 * Kept out of the mixin class so it stays two one-line injections.
 */
public final class GMicHooks {

    /** Set by the self-test to pick GMic without touching the user's saved choice. */
    static volatile boolean forceSelected;

    private static boolean announced;

    private GMicHooks() {
    }

    /** The microphone list with GMic added at the end. */
    public static List<String> withGMic(List<String> devices) {
        if (!GMicVoiceChat.config().enabled || devices == null || devices.contains(GMicMicrophone.DEVICE_NAME)) {
            return devices;
        }
        List<String> all = new ArrayList<>(devices);
        all.add(GMicMicrophone.DEVICE_NAME);
        return all;
    }

    /**
     * The GMic microphone when it is the one to use, otherwise null and
     * Simple Voice Chat opens its own.
     */
    public static Microphone createIfSelected() {
        GMicConfig config = GMicVoiceChat.config();
        if (!config.enabled) {
            return null;
        }

        try {
            String selected = selectedMicrophone();
            boolean chosen = forceSelected || GMicMicrophone.DEVICE_NAME.equals(selected);

            if (!chosen && config.useWhenNoMicrophone && (selected == null || selected.isEmpty()) && !hasOtherMicrophone()) {
                chosen = true;
                GMicVoiceChat.LOGGER.info("This PC has no microphone, so Simple Voice Chat gets GMic.");
            }
            if (!chosen) {
                return null;
            }

            GMicMicrophone microphone = new GMicMicrophone(GMicVoiceChat.hub());
            microphone.open();
            if (!announced) {
                announced = true;
                GMicVoiceChat.LOGGER.info("Simple Voice Chat is using the GMic microphone.");
            }
            return microphone;
        } catch (Throwable t) {
            // Never break the voice chat over this: it falls back to its own microphone.
            GMicVoiceChat.LOGGER.warn("Could not provide the GMic microphone; Simple Voice Chat uses its own.", t);
            return null;
        }
    }

    private static boolean hasOtherMicrophone() {
        for (String device : MicrophoneManager.deviceNames()) {
            if (!GMicMicrophone.DEVICE_NAME.equals(device)) {
                return true;
            }
        }
        return false;
    }

    /** True when Simple Voice Chat is set to the GMic microphone. */
    public static boolean isGMicSelected() {
        return GMicMicrophone.DEVICE_NAME.equals(selectedMicrophone());
    }

    /**
     * Makes GMic Simple Voice Chat's microphone, saves that in its config and
     * reopens its audio, exactly what picking it in its microphone list does.
     * False when Simple Voice Chat's config could not be reached.
     */
    public static boolean selectGMicInVoiceChat() {
        try {
            Object entry = microphoneEntry();
            if (entry == null) {
                return false;
            }
            Object saved = entry.getClass().getMethod("set", Object.class).invoke(entry, GMicMicrophone.DEVICE_NAME);
            (saved != null ? saved : entry).getClass().getMethod("save").invoke(saved != null ? saved : entry);
            reloadVoiceChatAudio();
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            GMicVoiceChat.LOGGER.warn("Could not select the GMic microphone in Simple Voice Chat.", e);
            return false;
        }
    }

    /** Reopens Simple Voice Chat's microphone, when it is connected to a server. */
    private static void reloadVoiceChatAudio() {
        try {
            Object client = Class.forName("de.maxhenkel.voicechat.voice.client.ClientManager").getMethod("getClient").invoke(null);
            if (client != null) {
                client.getClass().getMethod("reloadAudio").invoke(client);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            // Not connected, or the method moved: the next connection opens GMic anyway.
        }
    }

    private static Object microphoneEntry() throws ReflectiveOperationException {
        Class<?> client = Class.forName("de.maxhenkel.voicechat.VoicechatClient");
        Object config = client.getField("CLIENT_CONFIG").get(null);
        return config == null ? null : config.getClass().getField("microphone").get(config);
    }

    /**
     * The microphone saved in Simple Voice Chat's client config; empty means
     * "default". Read by reflection: the config classes are bundled and
     * relocated inside its jar, and going through them by name keeps this mod
     * from breaking when that packaging changes. Null when it cannot be read.
     */
    public static String selectedMicrophone() {
        try {
            Object entry = microphoneEntry();
            if (entry == null) {
                return null;
            }
            Object value = entry.getClass().getMethod("get").invoke(entry);
            return value == null ? "" : value.toString();
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }
}
