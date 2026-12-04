package com.g2806.gmicvoicechat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * Entry point shared by every loader.
 *
 * The mod adds one microphone to Simple Voice Chat: the phone, as the GMic
 * Windows app receives it. GMic serves that audio on a local port and this
 * mod reads it, so no audio driver or virtual cable is involved.
 */
public final class GMicVoiceChat {

    public static final String MOD_ID = "gmic_voicechat";
    public static final Logger LOGGER = LoggerFactory.getLogger("GMic Voice Chat");

    private static volatile GMicHub hub = new GMicHub(new GMicConfig());

    private GMicVoiceChat() {
    }

    /** Called once by the loader's client entry point. */
    public static void init(Path configDir) {
        GMicConfig config = GMicConfig.load(configDir.resolve(MOD_ID + ".json"));
        hub = new GMicHub(config);
        hub.start();
        LOGGER.info("GMic microphone ready: Simple Voice Chat can pick \"{}\".", GMicMicrophone.DEVICE_NAME);
        SelfTest.runIfRequested();
    }

    public static GMicConfig config() {
        return hub.config();
    }

    /** The one hub of this game session: both ways in, pairing, and what /gmic reports. */
    public static GMicHub hub() {
        return hub;
    }
}
