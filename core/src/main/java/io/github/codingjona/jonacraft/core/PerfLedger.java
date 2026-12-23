package io.github.codingjona.jonacraft.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLongArray;

/**
 * Bounded counters behind {@code /jonacraft perf}. Server-thread sections (goals, move controls, mod entities, block
 * entities, path searches) are plain arrays written only by the server thread; world generation stages run on
 * worker threads and use atomic arrays. Pure Java, so the arithmetic is covered by the Core self-test.
 *
 * <p>Sections nest (a path search inside a goal, a goal inside a mod entity's tick). Every section is recorded in
 * its own column, but only a section entered at nesting depth 0 adds to its module's exclusive total, so the
 * per-module totals never count the same nanosecond twice.
 */
public final class PerfLedger {
    /** Server-thread work that can be attributed to a module. */
    public enum Section { GOAL, MOVE, ENTITY, BLOCK_ENTITY, PATH }

    /** World generation stages per chunk (all content, vanilla included). */
    public enum Stage { NOISE, SURFACE, DECORATE }

    /** Short module names, indexed by {@link #moduleIndex}; the last one collects everything else. */
    public static final List<String> MODULES = List.of("core", "terra", "wildlife", "industry", "atmosphere",
            "voicechat", "visuals", "furniture", "building", "combat", "vanilla");
    public static final int VANILLA = MODULES.size() - 1;
    /** Tick durations kept for percentiles: one hour at 20 TPS. */
    public static final int MAX_TICK_SAMPLES = 72_000;

    private static final String PACKAGE = "io.github.codingjona.jonacraft.";
    private static final int SECTIONS = Section.values().length;
    private static final int STAGES = Stage.values().length;
    private static final int M = MODULES.size();

    private final long[] total = new long[M * SECTIONS];
    private final long[] calls = new long[M * SECTIONS];
    private final long[] tickNanos = new long[M * SECTIONS];
    private final long[] tickCalls = new long[M * SECTIONS];
    private final long[] worstNanos = new long[M * SECTIONS];
    private final long[] worstCalls = new long[M * SECTIONS];
    private final long[] exclusive = new long[M];
    private final long[] exclusiveTick = new long[M];
    private final long[] exclusiveWorst = new long[M];
    private long entitiesTicked;
    private long blockEntitiesTicked;
    private long ticks;
    private final long[] tickSamples;

    /** A ledger that keeps the last {@link #MAX_TICK_SAMPLES} tick times. */
    public PerfLedger() {
        this(MAX_TICK_SAMPLES);
    }

    /** {@code capacity} tick samples kept (at least 1); the placeholder before the first start keeps 1. */
    public PerfLedger(int capacity) {
        tickSamples = new long[Math.max(1, Math.min(MAX_TICK_SAMPLES, capacity))];
    }

    /** Size of the tick sample ring. */
    public int tickCapacity() { return tickSamples.length; }
    private long tickSum;
    private long tickMax;

    private final AtomicLongArray stageCount = new AtomicLongArray(STAGES);
    private final AtomicLongArray stageTotal = new AtomicLongArray(STAGES);
    private final AtomicLongArray stageMax = new AtomicLongArray(STAGES);
    /** Order-independent sum of per-chunk terrain hashes taken right after the surface stage, and its count. */
    private final java.util.concurrent.atomic.AtomicLong terrainDigest = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong terrainChunks = new java.util.concurrent.atomic.AtomicLong();
    private final AtomicLongArray featureCount = new AtomicLongArray(M);
    private final AtomicLongArray featureTotal = new AtomicLongArray(M);
    private final AtomicLongArray featureMax = new AtomicLongArray(M);
    private final String[] featureWorst = new String[M];
    /** Per placed feature (all modules): placements, nanoseconds and the slowest placement; the key is the feature. */
    private final java.util.concurrent.ConcurrentHashMap<Object, FeatureStat> featureStats =
            new java.util.concurrent.ConcurrentHashMap<>();
    /** How many of the costliest features {@link #describe} lists. */
    public static final int TOP_FEATURES = 30;

    private static final class FeatureStat {
        final String name;
        final java.util.concurrent.atomic.LongAdder count = new java.util.concurrent.atomic.LongAdder();
        final java.util.concurrent.atomic.LongAdder nanos = new java.util.concurrent.atomic.LongAdder();
        final java.util.concurrent.atomic.AtomicLong max = new java.util.concurrent.atomic.AtomicLong();

        FeatureStat(String name) {
            this.name = name;
        }
    }

    /** Module index for a class: {@code io.github.codingjona.jonacraft.<module>.*}, otherwise {@link #VANILLA}. */
    public static int moduleIndex(String className) {
        if (className == null || !className.startsWith(PACKAGE)) return VANILLA;
        int start = PACKAGE.length();
        int end = className.indexOf('.', start);
        if (end < 0) return VANILLA;
        int index = MODULES.indexOf(className.substring(start, end));
        return index < 0 ? VANILLA : index;
    }

    /** Module index for a registry namespace such as {@code jonacraft_terra}, otherwise {@link #VANILLA}. */
    public static int namespaceIndex(String namespace) {
        if (namespace == null || !namespace.startsWith("jonacraft_")) return VANILLA;
        int index = MODULES.indexOf(namespace.substring("jonacraft_".length()));
        return index < 0 ? VANILLA : index;
    }

    /** Server thread only. */
    public void record(int module, Section section, long nanos, boolean topLevel) {
        int m = clampModule(module);
        long n = Math.max(0L, nanos);
        int i = m * SECTIONS + section.ordinal();
        total[i] += n;
        calls[i]++;
        tickNanos[i] += n;
        tickCalls[i]++;
        if (topLevel) {
            exclusive[m] += n;
            exclusiveTick[m] += n;
        }
    }

    /** Server thread only: counts a ticked entity or block entity of any origin (no timing). */
    public void countEntity() { entitiesTicked++; }
    public void countBlockEntity() { blockEntitiesTicked++; }

    /** Server thread only: closes one server tick that took {@code nanos}. */
    public void endTick(long nanos) {
        long n = Math.max(0L, nanos);
        for (int i = 0; i < tickNanos.length; i++) {
            if (tickNanos[i] > worstNanos[i]) worstNanos[i] = tickNanos[i];
            if (tickCalls[i] > worstCalls[i]) worstCalls[i] = tickCalls[i];
            tickNanos[i] = 0;
            tickCalls[i] = 0;
        }
        for (int m = 0; m < M; m++) {
            if (exclusiveTick[m] > exclusiveWorst[m]) exclusiveWorst[m] = exclusiveTick[m];
            exclusiveTick[m] = 0;
        }
        tickSamples[(int) (ticks % tickSamples.length)] = n;
        ticks++;
        tickSum += n;
        if (n > tickMax) tickMax = n;
    }

    /** Any thread. */
    public void recordStage(Stage stage, long nanos) {
        int i = stage.ordinal();
        long n = Math.max(0L, nanos);
        stageCount.incrementAndGet(i);
        stageTotal.addAndGet(i, n);
        stageMax.accumulateAndGet(i, n, Math::max);
    }

    /** Any thread: one placed feature (outermost only) owned by {@code module}. */
    public void recordFeature(int module, long nanos) {
        recordFeature(module, nanos, null);
    }

    /** As {@link #recordFeature(int, long)}; {@code name} (may be null) is kept when this is the module's slowest. */
    public void recordFeature(int module, long nanos, String name) {
        int m = clampModule(module);
        long n = Math.max(0L, nanos);
        featureCount.incrementAndGet(m);
        featureTotal.addAndGet(m, n);
        if (n > featureMax.get(m)) {
            synchronized (featureWorst) {
                if (n > featureMax.get(m)) {
                    featureMax.set(m, n);
                    featureWorst[m] = name;
                }
            }
        }
    }

    /**
     * Any thread: one placed feature, by identity of {@code key} (the name is only asked once, for a new key).
     * Feeds the per-feature lines of {@link #describe}, which say where decoration time goes.
     */
    public void recordFeatureStat(Object key, java.util.function.Supplier<String> name, long nanos) {
        FeatureStat stat = featureStats.computeIfAbsent(key, k -> new FeatureStat(name.get()));
        long n = Math.max(0L, nanos);
        stat.count.increment();
        stat.nanos.add(n);
        stat.max.accumulateAndGet(n, Math::max);
    }

    /** Name of the module's slowest placement so far, or null. */
    public String featureWorstName(int module) {
        synchronized (featureWorst) {
            return featureWorst[clampModule(module)];
        }
    }

    public long ticks() { return ticks; }
    public long total(int module, Section section) { return total[clampModule(module) * SECTIONS + section.ordinal()]; }
    public long calls(int module, Section section) { return calls[clampModule(module) * SECTIONS + section.ordinal()]; }
    public long worstNanos(int module, Section section) {
        return worstNanos[clampModule(module) * SECTIONS + section.ordinal()];
    }
    public long worstCalls(int module, Section section) {
        return worstCalls[clampModule(module) * SECTIONS + section.ordinal()];
    }
    public long exclusive(int module) { return exclusive[clampModule(module)]; }
    public long exclusiveWorst(int module) { return exclusiveWorst[clampModule(module)]; }
    public long stageCount(Stage stage) { return stageCount.get(stage.ordinal()); }
    public long stageTotal(Stage stage) { return stageTotal.get(stage.ordinal()); }
    public long stageMax(Stage stage) { return stageMax.get(stage.ordinal()); }

    /**
     * Any thread: adds one chunk's terrain hash (blocks after noise and surface, before carvers and features, which
     * depend only on seed, generator and position). Summed after mixing with the position, so the result does not
     * depend on the order the worker threads finish chunks in.
     */
    public void recordTerrain(int chunkX, int chunkZ, long chunkHash) {
        long z = chunkHash ^ (((long) chunkX << 32) ^ (chunkZ & 0xffffffffL)) * 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        terrainDigest.addAndGet(z ^ (z >>> 31));
        terrainChunks.incrementAndGet();
    }

    public long terrainDigest() { return terrainDigest.get(); }
    public long terrainChunks() { return terrainChunks.get(); }
    public long featureCount(int module) { return featureCount.get(clampModule(module)); }
    public long featureTotal(int module) { return featureTotal.get(clampModule(module)); }
    public long featureMax(int module) { return featureMax.get(clampModule(module)); }

    /** Mean tick time in nanoseconds over all closed ticks (0 before the first). */
    public double meanTickNanos() { return ticks == 0 ? 0.0 : (double) tickSum / ticks; }
    public long maxTickNanos() { return tickMax; }

    /** Nearest-rank percentile (0..100) over the kept tick samples; 0 before the first tick. */
    public long tickPercentile(double percent) {
        int n = (int) Math.min(ticks, tickSamples.length);
        if (n == 0) return 0L;
        long[] copy = Arrays.copyOf(tickSamples, n);
        Arrays.sort(copy);
        double p = Math.max(0.0, Math.min(100.0, percent));
        int rank = (int) Math.ceil(p / 100.0 * n);
        return copy[Math.max(0, Math.min(n - 1, rank - 1))];
    }

    /** Human-readable, bounded report (at most one line per module plus a few summary lines). */
    public List<String> describe() {
        List<String> lines = new ArrayList<>();
        double t = Math.max(1, ticks);
        lines.add(String.format(Locale.ROOT, "perf: ticks=%d mspt mean=%.2f p50=%.2f p95=%.2f p99=%.2f max=%.2f"
                        + " | entities/t=%.1f blockEntities/t=%.1f", ticks, meanTickNanos() / 1e6,
                tickPercentile(50) / 1e6, tickPercentile(95) / 1e6, tickPercentile(99) / 1e6, tickMax / 1e6,
                entitiesTicked / t, blockEntitiesTicked / t));
        for (int m = 0; m < M; m++) {
            boolean any = false;
            StringBuilder b = new StringBuilder();
            b.append(String.format(Locale.ROOT, "perf %s: total %.3f ms/t (worst tick %.3f)", MODULES.get(m),
                    exclusive[m] / t / 1e6, exclusiveWorst[m] / 1e6));
            for (Section s : Section.values()) {
                int i = m * SECTIONS + s.ordinal();
                if (calls[i] == 0) continue;
                any = true;
                b.append(String.format(Locale.ROOT, " | %s %.3f ms/t worst %.3f, %.1f calls/t max %d",
                        s.name().toLowerCase(Locale.ROOT), total[i] / t / 1e6, worstNanos[i] / 1e6,
                        calls[i] / t, worstCalls[i]));
            }
            if (any) lines.add(b.toString());
        }
        for (Stage s : Stage.values()) {
            long c = stageCount(s);
            if (c == 0) continue;
            lines.add(String.format(Locale.ROOT, "perf worldgen %s: chunks=%d mean %.3f ms/chunk max %.3f",
                    s.name().toLowerCase(Locale.ROOT), c, stageTotal(s) / (double) c / 1e6, stageMax(s) / 1e6));
        }
        if (terrainChunks() > 0) {
            lines.add(String.format(Locale.ROOT, "perf worldgen terrain digest: %016x over %d chunks",
                    terrainDigest(), terrainChunks()));
        }
        long decorated = stageCount(Stage.DECORATE);
        for (int m = 0; m < M; m++) {
            long c = featureCount(m);
            if (c == 0) continue;
            lines.add(String.format(Locale.ROOT, "perf worldgen features %s: placements=%d %.3f ms/chunk"
                            + " (over %d decorated chunks) max %.3f ms/placement%s", MODULES.get(m), c,
                    featureTotal(m) / (double) Math.max(1, decorated) / 1e6, decorated, featureMax(m) / 1e6,
                    featureWorstName(m) == null ? "" : " (" + featureWorstName(m) + ")"));
        }
        List<FeatureStat> top = new ArrayList<>(featureStats.values());
        top.sort((a, b) -> Long.compare(b.nanos.sum(), a.nanos.sum()));
        for (FeatureStat stat : top.subList(0, Math.min(TOP_FEATURES, top.size()))) {
            lines.add(String.format(Locale.ROOT, "perf worldgen feature %s: placements=%d %.3f ms/chunk"
                            + " (over %d decorated chunks) mean %.4f ms/placement max %.3f", stat.name,
                    stat.count.sum(), stat.nanos.sum() / (double) Math.max(1, decorated) / 1e6, decorated,
                    stat.nanos.sum() / (double) Math.max(1, stat.count.sum()) / 1e6, stat.max.get() / 1e6));
        }
        return List.copyOf(lines);
    }

    private static int clampModule(int module) { return module < 0 || module >= M ? VANILLA : module; }
}
