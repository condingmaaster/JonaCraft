package io.github.codingjona.jonacraft.core;

import java.util.Arrays;

/**
 * Per worker thread state of the worldgen hooks (noise, surface, decoration, placed features). One array per thread,
 * stamped with the probe generation: state left over from an earlier measurement (a stage that threw, or perf
 * stopped and started again in the middle of a chunk) is cleared on first use instead of being recorded.
 */
public final class PerfWorldgen {
    public static final int NOISE = 0;
    public static final int SURFACE = 1;
    public static final int DECORATE = 2;
    /** Start of the outermost placed feature. */
    public static final int FEATURE = 3;
    /** Nesting depth of placed features (a feature placing other placed features). */
    public static final int FEATURE_DEPTH = 4;
    /** Module of the outermost placed feature. */
    public static final int FEATURE_MODULE = 5;
    private static final int GENERATION = 6;
    private static final ThreadLocal<long[]> STATE = ThreadLocal.withInitial(() -> new long[7]);

    private PerfWorldgen() {}

    /** Only call while {@link PerfProbe#enabled}; the array is this thread's, valid for the current measurement. */
    public static long[] state() {
        long[] s = STATE.get();
        int generation = PerfProbe.generation();
        if (s[GENERATION] != generation) {
            Arrays.fill(s, 0L);
            s[GENERATION] = generation;
        }
        return s;
    }

    /** Stage hook at HEAD. */
    public static void begin(int slot) {
        if (!PerfProbe.enabled) return;
        long[] s = state();
        if (slot == DECORATE) {
            // A decoration starts with no placed feature open; repairs the depth if a feature threw earlier.
            s[FEATURE] = 0L;
            s[FEATURE_DEPTH] = 0L;
        }
        s[slot] = System.nanoTime();
    }

    /** Stage hook at RETURN: elapsed nanoseconds since {@link #begin}, or -1 when nothing is to be recorded. */
    public static long end(int slot) {
        if (!PerfProbe.enabled) return -1L;
        long[] s = state();
        long start = s[slot];
        if (start == 0L) return -1L;
        s[slot] = 0L;
        return Math.max(0L, System.nanoTime() - start);
    }
}
