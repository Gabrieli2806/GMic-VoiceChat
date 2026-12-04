package com.g2806.gmicvoicechat;

import de.maxhenkel.voicechat.voice.client.microphone.Microphone;
import de.maxhenkel.voicechat.voice.client.microphone.MicrophoneManager;

/**
 * A check a developer can run without joining a server: started with
 * {@code -Dgmicvoicechat.selftest=true}, the game asks Simple Voice Chat for
 * its microphones the way its own code does, and reports in the log whether
 * GMic is listed, whether it is the one opened, and whether audio comes
 * through. Does nothing unless the property is set.
 */
final class SelfTest {

    private SelfTest() {
    }

    static void runIfRequested() {
        if (!Boolean.getBoolean("gmicvoicechat.selftest")) {
            return;
        }
        Thread thread = new Thread(SelfTest::run, "GMic self-test");
        thread.setDaemon(true);
        thread.start();
    }

    private static void run() {
        try {
            // Simple Voice Chat loads its client config during client start.
            long deadline = System.currentTimeMillis() + 120_000;
            while (GMicHooks.selectedMicrophone() == null) {
                if (System.currentTimeMillis() > deadline) {
                    GMicVoiceChat.LOGGER.error("SELFTEST FAIL: Simple Voice Chat's client config never loaded");
                    return;
                }
                Thread.sleep(500);
            }

            boolean listed = MicrophoneManager.deviceNames().contains(GMicMicrophone.DEVICE_NAME);
            if (!listed) {
                GMicVoiceChat.LOGGER.error("SELFTEST FAIL: GMic is not in Simple Voice Chat's microphone list (hook not applied)");
                return;
            }

            GMicHooks.forceSelected = true;
            Microphone microphone;
            try {
                microphone = MicrophoneManager.createMicrophone();
            } finally {
                GMicHooks.forceSelected = false;
            }
            if (!(microphone instanceof GMicMicrophone)) {
                GMicVoiceChat.LOGGER.error("SELFTEST FAIL: Simple Voice Chat opened {} instead of GMic", microphone.getClass().getName());
                microphone.close();
                return;
            }

            microphone.start();
            int frames = 0;
            double energy = 0;
            long until = System.currentTimeMillis() + 15_000;
            while (frames < 50 && System.currentTimeMillis() < until) {
                if (microphone.available() < GMicMicrophone.FRAME_SIZE) {
                    Thread.sleep(5);
                    continue;
                }
                for (short sample : microphone.read()) {
                    energy += (double) sample * sample;
                }
                frames++;
            }
            microphone.close();

            double rms = frames == 0 ? 0 : Math.sqrt(energy / (frames * (double) GMicMicrophone.FRAME_SIZE));
            if (frames < 50) {
                GMicVoiceChat.LOGGER.error("SELFTEST FAIL: listed and opened, but only {} frames of audio arrived in 15 s", frames);
            } else {
                GMicVoiceChat.LOGGER.info("SELFTEST PASS: listed, opened, {} frames read, rms {}", frames, Math.round(rms));
            }
        } catch (Throwable t) {
            GMicVoiceChat.LOGGER.error("SELFTEST FAIL", t);
        }
    }
}
