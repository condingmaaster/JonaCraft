package io.github.codingjona.jonacraft.voicechat.plugin;

import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.PlayerDisconnectedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStoppedEvent;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import io.github.codingjona.jonacraft.voicechat.JonaCraftVoicechat;
import io.github.codingjona.jonacraft.voicechat.SpeakerState;
import io.github.codingjona.jonacraft.voicechat.VoiceBridge;
import io.github.codingjona.jonacraft.voicechat.VoiceLogic;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Simple Voice Chat plugin, instantiated by that mod through the "voicechat" entrypoint. The only class of this
 * mod that touches voice chat API types. It turns microphone packets into a loudness number per speaker and
 * hands that number to {@link VoiceBridge}; decoded samples are measured and dropped at once.
 */
public final class WildlifeVoicechatPlugin implements VoicechatPlugin {
    private static final Logger LOGGER = LoggerFactory.getLogger(JonaCraftVoicechat.MOD_ID);
    private static final long STALE_MILLIS = 60_000L;
    private static final int SWEEP_EVERY_PACKETS = 2048;

    /** State of one speaker; guarded by its own monitor. */
    private static final class Speaker {
        final SpeakerState state = new SpeakerState();
        OpusDecoder decoder;
        boolean decoderFailed;

        void close() {
            OpusDecoder d = decoder;
            decoder = null;
            if (d != null) {
                try {
                    if (!d.isClosed()) d.close();
                } catch (RuntimeException ignored) {
                    // Nothing to recover: the decoder is dropped either way.
                }
            }
        }
    }

    private final Map<UUID, Speaker> speakers = new ConcurrentHashMap<>();
    private volatile boolean warned;
    private volatile boolean disabledLogged;
    private volatile boolean fallbackLogged;
    private int sinceSweep;

    @Override
    public String getPluginId() {
        return JonaCraftVoicechat.MOD_ID;
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(MicrophonePacketEvent.class, this::onMicrophone);
        registration.registerEvent(PlayerDisconnectedEvent.class, this::onDisconnect);
        registration.registerEvent(VoicechatServerStoppedEvent.class, event -> closeAll());
        LOGGER.info("Voice bridge registered with Simple Voice Chat (measuring every {}th packet)",
                VoiceLogic.MEASURE_EVERY);
    }

    /** Runs on a voice chat thread, never on the server thread. Must not touch the world. */
    private void onMicrophone(MicrophonePacketEvent event) {
        try {
            if (!VoiceBridge.config().enabled()) {
                if (!disabledLogged) {
                    disabledLogged = true;
                    LOGGER.info("Microphone packets arrive, but the voice bridge is disabled (enabled=false): no"
                            + " voice noise is posted");
                }
                return;
            }
            VoicechatConnection sender = event.getSenderConnection();
            if (sender == null || sender.getPlayer() == null) return;
            byte[] opus = event.getPacket().getOpusEncodedData();
            if (opus == null || opus.length == 0) return; // end-of-speech marker
            UUID id = sender.getPlayer().getUuid();
            boolean whisper = event.getPacket().isWhispering();
            long now = System.nanoTime() / 1_000_000L;
            Speaker speaker = speakers.get(id);
            if (speaker == null) {
                Speaker created = new Speaker();
                speaker = speakers.putIfAbsent(id, created);
                if (speaker == null) {
                    speaker = created;
                    LOGGER.info("First microphone packet of speaker {} received from Simple Voice Chat"
                            + " (whispering={})", id, whisper);
                }
            }
            float level = SpeakerState.UNMEASURED;
            boolean post = false;
            boolean whispered = false;
            synchronized (speaker) {
                if (speaker.state.onPacket(whisper, now)) {
                    speaker.state.measured(measure(speaker, event, opus));
                }
                if (speaker.state.due(now)) {
                    whispered = speaker.state.whispered();
                    level = speaker.state.drain(now);
                    post = true;
                }
            }
            if (post) {
                VoiceBridge.submit(id, level == SpeakerState.UNMEASURED ? VoiceLogic.FIXED_LEVEL : level, whispered);
            }
            if (++sinceSweep >= SWEEP_EVERY_PACKETS) {
                sinceSweep = 0;
                sweep(now);
            }
        } catch (RuntimeException | LinkageError e) {
            if (!warned) {
                warned = true;
                LOGGER.warn("Voice bridge could not read a microphone packet (further errors are not logged): {}",
                        e.toString());
            }
        }
    }

    /** Decodes one packet to measure its level; the samples never leave this method. */
    private float measure(Speaker speaker, MicrophonePacketEvent event, byte[] opus) {
        if (speaker.decoderFailed) return VoiceLogic.FIXED_LEVEL;
        try {
            if (speaker.decoder == null || speaker.decoder.isClosed()) {
                speaker.decoder = event.getVoicechat().createDecoder();
            }
            return VoiceLogic.level(VoiceLogic.rms(speaker.decoder.decode(opus)));
        } catch (RuntimeException | LinkageError e) {
            speaker.decoderFailed = true;
            speaker.close();
            if (!fallbackLogged) {
                fallbackLogged = true;
                LOGGER.warn("Voice bridge could not decode a microphone packet; this speaker's voice now counts as"
                        + " a fixed normal speaking level {} (logged once): {}", VoiceLogic.FIXED_LEVEL, e.toString());
            }
            return VoiceLogic.FIXED_LEVEL;
        }
    }

    private void onDisconnect(PlayerDisconnectedEvent event) {
        Speaker speaker = speakers.remove(event.getPlayerUuid());
        if (speaker != null) {
            synchronized (speaker) {
                speaker.close();
            }
        }
    }

    private void sweep(long now) {
        speakers.entrySet().removeIf(entry -> {
            Speaker speaker = entry.getValue();
            synchronized (speaker) {
                if (!speaker.state.stale(now, STALE_MILLIS)) return false;
                speaker.close();
                return true;
            }
        });
    }

    private void closeAll() {
        for (UUID id : speakers.keySet()) {
            Speaker speaker = speakers.remove(id);
            if (speaker != null) {
                synchronized (speaker) {
                    speaker.close();
                }
            }
        }
    }
}
