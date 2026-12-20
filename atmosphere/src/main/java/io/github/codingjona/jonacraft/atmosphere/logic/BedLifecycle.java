package io.github.codingjona.jonacraft.atmosphere.logic;

/**
 * Decides when the client may create and when it must give up the looping sound instance of a wind bed.
 * Pure bookkeeping: the client reports what it sees every tick and carries out the returned action.
 * <p>
 * Guarantees: at most one instance per bed is held at any time; an instance is always released (the client
 * stops it in the sound engine) before its handle is dropped; a new instance is never started in the same
 * step in which the old one is released, and not before the retry delay since the previous start has passed.
 * <p>
 * Slots are numbered; the no-argument constructor has one slot per {@link BedMixer.Bed}. The stream voices and the
 * mountain wind use their own instances with their own slot counts and the same guarantees.
 */
public final class BedLifecycle {
    /** Minimum number of client ticks between two starts of the same bed. */
    public static final int RETRY_TICKS = 40;

    public enum Action {
        /** Nothing to do. */
        NONE,
        /** Create a new instance and hand it to the sound engine. Only returned while no instance is held. */
        START,
        /** Stop the held instance in the sound engine, then forget it. Only returned while one is held. */
        RELEASE
    }

    private final boolean[] held;
    private final long[] retryAt;

    /** One slot per biome bed. */
    public BedLifecycle() {
        this(BedMixer.Bed.values().length);
    }

    /** {@code slots} independent looping sounds (at least one). */
    public BedLifecycle(int slots) {
        if (slots < 1) throw new IllegalArgumentException("slots");
        held = new boolean[slots];
        retryAt = new long[slots];
    }

    public int slots() {
        return held.length;
    }

    /**
     * One decision per bed and client tick.
     *
     * @param now         client tick counter, never decreasing
     * @param audible     {@link BedMixer#audible}: the bed is fading in, playing or still fading out
     * @param engineReady the sound engine would keep a new instance (master and category volume above zero)
     * @param alive       the held instance is still known to the sound engine and not stopped; ignored
     *                    while no instance is held
     */
    public Action step(BedMixer.Bed bed, long now, boolean audible, boolean engineReady, boolean alive) {
        return step(bed.ordinal(), now, audible, engineReady, alive);
    }

    /** Same as {@link #step(BedMixer.Bed, long, boolean, boolean, boolean)} for a numbered slot. */
    public Action step(int slot, long now, boolean audible, boolean engineReady, boolean alive) {
        int i = slot;
        if (held[i]) {
            if (audible && engineReady && alive) return Action.NONE;
            held[i] = false;                                  // faded out, engine dropped it or would drop it
            return Action.RELEASE;
        }
        if (audible && engineReady && now >= retryAt[i]) {
            held[i] = true;
            retryAt[i] = now + RETRY_TICKS;
            return Action.START;
        }
        return Action.NONE;
    }

    /** True while the client holds an instance for this bed. */
    public boolean held(BedMixer.Bed bed) {
        return held[bed.ordinal()];
    }

    /** True while the client holds an instance for this slot. */
    public boolean held(int slot) {
        return held[slot];
    }

    /** True when a start for this free slot would be allowed now (nothing held, retry delay over). */
    public boolean canStartAt(int slot, long now) {
        return !held[slot] && now >= retryAt[slot];
    }

    /** Level unloaded: the client has released every instance; forget everything including retry delays. */
    public void reset() {
        for (int i = 0; i < held.length; i++) {
            held[i] = false;
            retryAt[i] = 0;
        }
    }
}
