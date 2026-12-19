package io.github.codingjona.jonacraft.core;

/**
 * Entry points for the measuring mixins. Off by default: every hook first reads {@link #enabled} and does nothing
 * else while it is false (one volatile read per hooked call). Switched on by {@code /jonacraft perf start}.
 *
 * <p>Server-thread sections keep a small module stack so a path search can be charged to the goal that asked for
 * it. World generation hooks run on worker threads and only use {@link #ledger()} (thread-safe there).
 */
public final class PerfProbe {
    /** Read by every hook first; written only by the perf command on the server thread. */
    public static volatile boolean enabled;
    // Placeholder (one tick sample) until the first start; the full ledger is only allocated by start().
    private static volatile PerfLedger ledger = new PerfLedger(1);
    private static final int MAX_DEPTH = 32;
    private static final int[] STACK = new int[MAX_DEPTH];
    private static int depth;
    private static long tickStart;
    private static volatile int generation;

    private static final ClassValue<Integer> MODULE = new ClassValue<>() {
        @Override protected Integer computeValue(Class<?> type) { return PerfLedger.moduleIndex(type.getName()); }
    };

    private PerfProbe() {}

    public static PerfLedger ledger() { return ledger; }

    /** Changes on every {@link #start()}, so worker-thread hooks can drop state from an earlier measurement. */
    public static int generation() { return generation; }

    /** Module index of a class by its package ({@link PerfLedger#VANILLA} for anything not JonaCraft). */
    public static int moduleOf(Class<?> type) { return type == null ? PerfLedger.VANILLA : MODULE.get(type); }

    public static boolean isMod(int module) { return module != PerfLedger.VANILLA; }

    /** Low bits of a section's start value that carry the stack depth at entry (start times lose 32 ns). */
    private static final long DEPTH_BITS = 31L;

    /**
     * Server thread: opens a section for {@code module}; returns its start value: the start time with the stack
     * depth at entry in the low five bits. {@link #exit} restores that depth, so a section that threw (its exit
     * never ran) is repaired by the next exit of an outer section, not only at the next tick.
     */
    public static long enter(int module) {
        int at = Math.min(depth, MAX_DEPTH - 1);
        STACK[at] = module;
        depth = at + 1;
        long start = (System.nanoTime() & ~DEPTH_BITS) | at;
        return start == 0L ? 1L : start;
    }

    /** Server thread: closes the section opened by {@link #enter}. A zero start (hook was off at entry) is ignored. */
    public static void exit(int module, PerfLedger.Section section, long start) {
        if (start == 0L) return;
        int at = (int) (start & DEPTH_BITS);
        long nanos = Math.max(0L, System.nanoTime() - (start & ~DEPTH_BITS));
        depth = at;
        ledger.record(module, section, nanos, at == 0);
    }

    /** Server thread: module of the innermost open section, or {@link PerfLedger#VANILLA}. */
    public static int currentModule() {
        return depth <= 0 ? PerfLedger.VANILLA : STACK[Math.min(depth, MAX_DEPTH) - 1];
    }

    /** Server thread, start of a server tick. Also repairs the stack if a section threw. */
    public static void startTick() {
        depth = 0;
        tickStart = enabled ? System.nanoTime() : 0L;
    }

    /** Server thread, end of a server tick. */
    public static void endTick() {
        if (tickStart == 0L) return;
        ledger.endTick(System.nanoTime() - tickStart);
        tickStart = 0L;
    }

    /** Server thread: clears all counters and starts measuring. */
    public static void start() {
        ledger = new PerfLedger();
        generation++;
        depth = 0;
        tickStart = 0L;
        enabled = true;
    }

    /** Server thread: stops measuring; the counters stay readable until the next start. */
    public static void stop() {
        enabled = false;
        tickStart = 0L;
    }
}
