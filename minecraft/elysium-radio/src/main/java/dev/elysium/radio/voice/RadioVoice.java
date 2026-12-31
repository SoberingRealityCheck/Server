package dev.elysium.radio.voice;

import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.audiochannel.StaticAudioChannel;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStoppedEvent;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoderMode;
import dev.elysium.radio.Airwaves;
import dev.elysium.radio.Signal;
import java.util.HashMap;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Carries voices from walkie-talkie to walkie-talkie through Simple Voice Chat. Loaded by that mod, so only where it is installed. */
public final class RadioVoice implements VoicechatPlugin {
    private static final String CATEGORY = "walkie_talkie";
    /** 20 ms frames of noise after the button is let go. */
    private static final int TAIL = 6;

    private volatile VoicechatServerApi api;
    private final Map<UUID, Speaker> speakers = new ConcurrentHashMap<>();

    @Override public String getPluginId() { return "elysium_radio"; }

    @Override public void registerEvents(EventRegistration events) {
        events.registerEvent(VoicechatServerStartedEvent.class, started -> {
            api = started.getVoicechat();
            api.registerVolumeCategory(api.volumeCategoryBuilder().setId(CATEGORY).setName("Walkie-Talkies").setNameTranslationKey("voicechat.elysium_radio.category").build());
            Airwaves.released = this::released;
        });
        events.registerEvent(VoicechatServerStoppedEvent.class, stopped -> {
            Airwaves.released = id -> {};
            speakers.values().forEach(Speaker::close);
            speakers.clear();
            api = null;
        });
        events.registerEvent(MicrophonePacketEvent.class, this::spoken);
    }

    private void spoken(MicrophonePacketEvent event) {
        VoicechatConnection from = event.getSenderConnection();
        if (from == null || api == null) return;
        UUID id = from.getPlayer().getUuid();
        byte[] opus = event.getPacket().getOpusEncodedData();
        if (opus == null || !Airwaves.talking(id)) return;
        Map<UUID, Double> listeners = Airwaves.listeners(id);
        if (listeners.isEmpty()) return;
        // Fallen silent without letting go: the hiss stops, but nobody signs off.
        if (opus.length == 0) { Speaker known = speakers.get(id); if (known != null) known.pause(); return; }
        speakers.computeIfAbsent(id, k -> new Speaker()).say(opus, listeners);
    }

    /** Taken off the map first, so that it is closed once even when two threads come here. */
    private void released(UUID id) {
        Speaker speaker = speakers.remove(id);
        if (speaker != null) speaker.over();
    }

    /** One voice on the air. Listeners who hear it about as clearly share what is sent to them. */
    private final class Speaker {
        private final OpusDecoder decoder = api.createDecoder();
        private final Map<Integer, Beam> beams = new HashMap<>();
        private boolean closed;

        synchronized void say(byte[] opus, Map<UUID, Double> listeners) {
            if (closed) return;
            short[] voice = decoder.decode(opus);
            if (voice == null || voice.length == 0) return;
            Map<Integer, Map<UUID, Double>> sorted = new HashMap<>();
            listeners.forEach((id, clear) -> sorted.computeIfAbsent(Signal.bars(clear), k -> new HashMap<>()).put(id, clear));
            beams.forEach((bars, beam) -> { if (!sorted.containsKey(bars)) beam.aim(Map.of()); });
            sorted.forEach((bars, to) -> {
                Beam beam = beams.computeIfAbsent(bars, k -> new Beam());
                beam.aim(to);
                beam.send(beam.crackle.voice(voice, to.values().stream().mapToDouble(d -> d).average().orElse(1)));
            });
        }

        synchronized void pause() { if (!closed) beams.values().forEach(b -> { if (b.channel != null) b.channel.flush(); }); }

        synchronized void over() {
            if (closed) return;
            for (int n = 0; n < TAIL; n++) for (Beam beam : beams.values()) if (!beam.to.isEmpty()) beam.send(beam.crackle.tail(n, TAIL));
            pause();
            close();
        }

        synchronized void close() {
            if (closed) return;
            closed = true;
            decoder.close();
            beams.values().forEach(b -> b.encoder.close());
        }
    }

    private final class Beam {
        final Crackle crackle = new Crackle(new SplittableRandom());
        final OpusEncoder encoder = api.createEncoder(OpusEncoderMode.VOIP);
        final StaticAudioChannel channel = api.createStaticAudioChannel(UUID.randomUUID());
        java.util.Set<UUID> to = java.util.Set.of();

        Beam() {
            if (channel == null) return;
            channel.setCategory(CATEGORY);
            channel.setBypassGroupIsolation(true);
        }

        void aim(Map<UUID, Double> listeners) {
            if (channel == null || listeners.keySet().equals(to)) return;
            to = java.util.Set.copyOf(listeners.keySet());
            channel.clearTargets();
            for (UUID id : to) { VoicechatConnection c = api.getConnectionOf(id); if (c != null) channel.addTarget(c); }
        }

        void send(short[] frame) {
            if (channel == null) return;
            channel.send(encoder.encode(frame));
            to.forEach(Airwaves::hearing);
        }
    }
}
