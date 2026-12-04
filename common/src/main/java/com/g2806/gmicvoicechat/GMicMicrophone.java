package com.g2806.gmicvoicechat;

import de.maxhenkel.voicechat.voice.client.MicrophoneException;
import de.maxhenkel.voicechat.voice.client.microphone.Microphone;

/**
 * The phone, presented to Simple Voice Chat as one of its microphones.
 *
 * Simple Voice Chat asks how many samples are waiting and takes one frame at
 * a time, exactly as it does with a sound card. Because this is a real
 * microphone to it, push-to-talk, voice activation, mute, noise suppression
 * and the microphone test all work as they do for any other device.
 *
 * The audio comes from the {@link GMicHub}, which outlives any one
 * microphone: Simple Voice Chat opens and closes microphones as it likes,
 * while the phone stays connected.
 */
public final class GMicMicrophone implements Microphone {

    /** The name shown in Simple Voice Chat's microphone list, and saved in its config. */
    public static final String DEVICE_NAME = "GMic (phone)";

    /** One Simple Voice Chat frame: 20 ms at 48 kHz. */
    public static final int FRAME_SIZE = 960;

    private final GMicHub hub;
    private final AudioRing ring;
    private final TapClient.Sink sink = this::onAudio;
    private volatile boolean open;
    private volatile boolean started;

    public GMicMicrophone(GMicHub hub) {
        this.hub = hub;
        ring = new AudioRing(hub.config().maxBufferSamples());
    }

    @Override
    public void open() throws MicrophoneException {
        if (open) {
            throw new MicrophoneException("Microphone already open");
        }
        // Opening never fails because no phone is connected: until one is,
        // this microphone is simply silent. Failing here would stop the whole
        // voice chat with an error.
        open = true;
    }

    private void onAudio(byte[] pcm, int length) {
        if (started) {
            // Read each time, so the volume slider takes effect while talking.
            ring.write(pcm, length, hub.config().gain());
        }
    }

    @Override
    public void start() {
        if (open && !started) {
            ring.clear();
            started = true;
            // Audio that arrives while Simple Voice Chat is not listening is
            // not kept: it would come out late when listening resumes.
            hub.setListener(sink);
        }
    }

    @Override
    public void stop() {
        started = false;
        hub.clearListener(sink);
        ring.clear();
    }

    @Override
    public void close() {
        stop();
        open = false;
    }

    @Override
    public boolean isOpen() {
        return open;
    }

    @Override
    public boolean isStarted() {
        return started;
    }

    @Override
    public int available() {
        return ring.available();
    }

    @Override
    public short[] read() {
        short[] frame = new short[FRAME_SIZE];
        // A short read gives silence rather than a partial frame.
        ring.read(frame);
        return frame;
    }

    // The two methods below are part of the Microphone interface from Simple
    // Voice Chat 2.7 on. They carry no @Override so the same class also
    // satisfies 2.6, where they do not exist.

    public String getDeviceName() {
        return DEVICE_NAME;
    }

    public boolean isDisconnected() {
        // No phone is "silent", not "unplugged": reporting a disconnect
        // would make Simple Voice Chat fall back to another microphone.
        return false;
    }

    /** True while a phone's audio is arriving, by either way in. */
    public boolean isReceiving() {
        return hub.isReceiving();
    }
}
