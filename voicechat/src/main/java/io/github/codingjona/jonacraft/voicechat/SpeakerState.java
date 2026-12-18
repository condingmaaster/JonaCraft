package io.github.codingjona.jonacraft.voicechat;

/**
 * Per-speaker bookkeeping between two posted noises: which packets get measured, the loudest level seen in the
 * current window and whether the whole window was whispered. Holds numbers only, never audio. Not thread-safe;
 * the caller serialises access per speaker.
 */
public final class SpeakerState {
    /** Returned by {@link #drain(long)} when nothing was measured in the window. */
    public static final float UNMEASURED = -1f;

    private long packets;
    private int windowPackets;
    private boolean anyNormal;
    private float peak = UNMEASURED;
    private long lastDrain;
    private boolean drained;
    private long lastSeen;

    /** Counts a packet; true when this one should be measured (the first and then every n-th). */
    public boolean onPacket(boolean whispering, long nowMillis) {
        lastSeen = nowMillis;
        windowPackets++;
        anyNormal |= !whispering;
        return packets++ % VoiceLogic.MEASURE_EVERY == 0;
    }

    public void measured(float level) {
        peak = Math.max(peak, VoiceLogic.clamp01(level));
    }

    /** True when the window has content and the post interval since the last drain has passed. */
    public boolean due(long nowMillis) {
        return windowPackets > 0
                && (!drained || VoiceLogic.due(lastDrain, nowMillis, VoiceLogic.POST_INTERVAL_MILLIS));
    }

    /** A window counts as whispered only when every packet in it was. */
    public boolean whispered() {
        return windowPackets > 0 && !anyNormal;
    }

    /** Ends the window: returns its loudest measured level (or UNMEASURED) and starts a new one. */
    public float drain(long nowMillis) {
        float result = peak;
        peak = UNMEASURED;
        windowPackets = 0;
        anyNormal = false;
        lastDrain = nowMillis;
        drained = true;
        return result;
    }

    public boolean stale(long nowMillis, long maxIdleMillis) {
        return nowMillis < lastSeen || nowMillis - lastSeen > maxIdleMillis;
    }

    public long packets() { return packets; }
}
