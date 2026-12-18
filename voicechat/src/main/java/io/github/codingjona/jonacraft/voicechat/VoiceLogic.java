package io.github.codingjona.jonacraft.voicechat;

/**
 * Pure arithmetic of the voice bridge: sample block to loudness, loudness to hearing range, and the gates.
 * No Minecraft and no voice chat classes; only numbers go in and out.
 */
public final class VoiceLogic {
    /** Below this level (dB relative to full scale) a block counts as silence. */
    public static final float SILENCE_DB = -50f;
    /** At or above this level a block counts as shouting. */
    public static final float LOUD_DB = -15f;
    /** Loudness assumed when a packet could not be measured: a normal speaking voice. */
    public static final float FIXED_LEVEL = 0.5f;
    public static final float WHISPER_FACTOR = 0.5f;
    /** Only every n-th packet of a speaker is measured. */
    public static final int MEASURE_EVERY = 5;
    /** At most one noise per player in this many server ticks. */
    public static final int POST_INTERVAL_TICKS = 10;
    /** The same interval on the voice thread, which has no tick clock. */
    public static final long POST_INTERVAL_MILLIS = POST_INTERVAL_TICKS * 50L;
    /** At most one summary log line per speaker in this many server ticks. */
    public static final int SUMMARY_INTERVAL_TICKS = 200;

    private VoiceLogic() {}

    /** Root mean square of 16-bit samples as a fraction of full scale, 0..1. Empty or null is 0. */
    public static float rms(short[] samples) {
        if (samples == null || samples.length == 0) return 0f;
        double sum = 0.0;
        for (short s : samples) sum += (double) s * s;
        return (float) Math.min(1.0, Math.sqrt(sum / samples.length) / 32768.0);
    }

    /** Maps an RMS fraction to a loudness 0..1 on a decibel scale between silence and shouting. */
    public static float level(float rms) {
        if (!(rms > 0f)) return 0f;
        double db = 20.0 * Math.log10(Math.min(1f, rms));
        return clamp01((float) ((db - SILENCE_DB) / (LOUD_DB - SILENCE_DB)));
    }

    /**
     * Hearing range in blocks for a loudness. Silence (0 or unreadable) gives 0, which means "post nothing";
     * anything louder is scaled between the bounds, and whispering halves the result.
     */
    public static float range(float level, boolean whisper, float minRange, float maxRange) {
        if (!(level > 0f) || minRange != minRange || maxRange != maxRange) return 0f;
        float min = Math.max(0f, minRange);
        float max = Math.max(min, maxRange);
        float range = min + (max - min) * clamp01(level);
        return whisper ? range * WHISPER_FACTOR : range;
    }

    /** Spectators never make noise; creative players only when the config says so. */
    public static boolean mayPost(boolean enabled, boolean alive, boolean spectator, boolean creative,
                                  boolean ignoreCreative) {
        return enabled && alive && !spectator && !(creative && ignoreCreative);
    }

    /** Why a voice sample was or was not turned into a noise; used for the decision and for the log. */
    public enum Gate {
        OK("posted"),
        DISABLED("enabled=false"),
        DEAD("the player is dead"),
        SPECTATOR("spectators never make voice noise"),
        CREATIVE("creative mode and ignore_creative=true"),
        SILENT("the measured loudness is silence");

        private final String reason;

        Gate(String reason) { this.reason = reason; }

        public String reason() { return reason; }
    }

    /** The first gate that stops a sample, or OK. Agrees with {@link #mayPost} and {@link #range}. */
    public static Gate gate(boolean enabled, boolean alive, boolean spectator, boolean creative,
                            boolean ignoreCreative, float level) {
        if (!enabled) return Gate.DISABLED;
        if (!alive) return Gate.DEAD;
        if (spectator) return Gate.SPECTATOR;
        if (creative && ignoreCreative) return Gate.CREATIVE;
        return level > 0f ? Gate.OK : Gate.SILENT;
    }

    /** Inverse of {@link #level} for documentation and tests: the loudness of a level given in dBFS. */
    public static float levelOfDb(float db) {
        return clamp01((db - SILENCE_DB) / (LOUD_DB - SILENCE_DB));
    }

    /** True when at least {@code interval} has passed since {@code last}; a clock that ran backwards is due. */
    public static boolean due(long last, long now, long interval) {
        return now < last || now - last >= interval;
    }

    public static float clamp01(float value) {
        return value != value ? 0f : Math.max(0f, Math.min(1f, value));
    }
}
