package dev.elysium.radio.test;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.util.UUID;

/** Speaks for the stand-in on the server; writes down what arrives on the client as raw 48 kHz samples. */
public final class VoiceTest implements VoicechatPlugin {
    static volatile VoicechatServerApi api;
    private DataOutputStream heard;

    @Override public String getPluginId() { return "elysium_radio_test"; }

    @Override public void registerEvents(EventRegistration events) {
        events.registerEvent(VoicechatServerStartedEvent.class, e -> api = e.getVoicechat());
        events.registerEvent(ClientReceiveSoundEvent.StaticSound.class, e -> {
            try {
                if (heard == null) heard = new DataOutputStream(Files.newOutputStream(RadioTest.OUT.resolve("heard.raw")));
                for (short s : e.getRawAudio()) heard.writeShort(s);
                heard.flush();
            } catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
        });
    }

    /** Something like a vowel, 20 ms at a time in real time: a 140 Hz buzz with syllables. */
    static void speak(UUID who, int frames) {
        Thread.ofPlatform().start(() -> {
            var connection = api.getConnectionOf(who);
            var sender = api.createAudioSender(connection);
            RadioTest.check("the stand-in may speak", api.registerAudioSender(sender), "");
            var encoder = api.createEncoder();
            try {
                for (int f = 0; f < frames; f++) {
                    short[] frame = new short[960];
                    for (int n = 0; n < 960; n++) {
                        double t = (f * 960 + n) / 48_000.0, loud = Math.max(0, Math.sin(2 * Math.PI * 3 * t)), v = 0;
                        for (int h = 1; h < 30; h++) v += Math.sin(2 * Math.PI * 140 * h * t) / h;
                        frame[n] = (short) (7000 * loud * v);
                    }
                    sender.send(encoder.encode(frame));
                    Thread.sleep(20);
                }
                sender.reset();
            } catch (InterruptedException stop) { return; }
            finally { encoder.close(); api.unregisterAudioSender(sender); }
        });
    }
}
