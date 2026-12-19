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
    private static volatile PerfLedger ledger = new PerfLedger();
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

    /** Server thread: opens a section for {@code module}; returns its start time. */
    public static long enter(int module) {
        if (depth < MAX_DEPTH) STACK[depth] = module;
        depth++;
        return System.nanoTime();
    }

    /** Server thread: closes the section opened by {@link #enter}. A zero start (hook was off at entry) is ignored. */
    public static void exit(int module, PerfLedger.Section section, long start) {
        if (start == 0L) return;
        long nanos = System.nanoTime() - start;
        if (depth > 0) depth--;
        ledger.record(module, section, nanos, depth == 0);
    }

    /** Server thread: module of the innermost open section, or {@link PerfLedger#VANILLA}. */
    public static int currentModule() {
        if (depth <= 0) return PerfLedger.VANILLA;
        return depth <= MAX_DEPTH ? STACK[depth - 1] : PerfLedger.VANILLA;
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
