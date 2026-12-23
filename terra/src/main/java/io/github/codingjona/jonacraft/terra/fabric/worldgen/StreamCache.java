package io.github.codingjona.jonacraft.terra.fabric.worldgen;

import io.github.codingjona.jonacraft.terra.CooperativeCells;
import io.github.codingjona.jonacraft.terra.StreamPlanner;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import io.github.codingjona.jonacraft.terra.GenerationCache;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelSimulatedReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * Shared, bounded cache of noise heights and planned streams for one world. Values are pure functions of the
 * seed, so dropping the cache or computing an entry twice on two worldgen threads changes nothing in the
 * output. Heights come from the noise router's final density at a few points of the column, without loading
 * or generating any chunk. The density is evaluated through memoised copies of the router ({@link StreamDensity}),
 * which compute the climate splines once per column instead of once per sample (about 20 times cheaper, same
 * values).
 */
public final class StreamCache {
    /**
     * Generation sizes (at most twice as many entries are held). One stream needs a few hundred to about two
     * thousand lattice heights and a chunk looks at about 300 spring cells, so one generation covers the
     * streams of a generation area of several hundred blocks; older values are recomputed when needed.
     */
    private static final int HEIGHT_GENERATION = 65_536;
    private static final int STREAM_GENERATION = 2_048;
    private static final int CHUNK_GENERATION = 1_024;
    /** Fixed scan start of {@link #densityHeight}: above most Highlands ground, below the highest peaks. */
    private static final int START_Y = 256;
    /** One cache per level (only levels whose generator plans streams get one); cleared at server stop. */
    private static final java.util.Map<ServerLevel, StreamCache> CACHES = new java.util.concurrent.ConcurrentHashMap<>();

    private final ChunkGenerator generator;
    private final RandomState random;
    private final ServerLevel level;
    private final StreamPlanner.Params params;
    private final GenerationCache<Long, Integer> heights = new GenerationCache<>(HEIGHT_GENERATION);
    private final GenerationCache<Long, Optional<StreamPlanner.Stream>> streams = new GenerationCache<>(STREAM_GENERATION);
    /** Planned stream columns of a chunk (keys of {@link StreamPlanner#key}), for {@link #guardsWater}. */
    private final GenerationCache<Long, LongSet> chunkColumns = new GenerationCache<>(CHUNK_GENERATION);
    /** Surface water at pit columns ({@link StreamPlanner.Terrain#water}), see {@link LakeProbe}. */
    private final GenerationCache<Long, Integer> lakes = new GenerationCache<>(CHUNK_GENERATION * 4);
    private volatile LakeProbe probe;
    /** Lake queries (cache misses), those that found water, and their nanoseconds (debug statistics). */
    final AtomicLong lakeQueries = new AtomicLong();
    final AtomicLong lakeFound = new AtomicLong();
    final AtomicLong lakeNanos = new AtomicLong();
    /** Columns where the probe found water (x, z, top), at most 512, for the lake check of the debug command. */
    final ConcurrentLinkedQueue<int[]> lakeSamples = new ConcurrentLinkedQueue<>();
    /** Memoised density copies, one lent to each thread that is scanning a column (see {@link StreamDensity}). */
    private final ConcurrentLinkedQueue<StreamDensity> densities = new ConcurrentLinkedQueue<>();
    /** Noise column evaluations and the nanoseconds they took (debug statistics). */
    final AtomicLong samples = new AtomicLong();
    final AtomicLong sampleNanos = new AtomicLong();
    /** Spring cells planned (cache misses) and the nanoseconds planning took, noise samples included. */
    final AtomicLong plans = new AtomicLong();
    final AtomicLong planNanos = new AtomicLong();
    /** Feature calls (one per generated Highlands chunk) and their total nanoseconds, planning included. */
    final AtomicLong chunks = new AtomicLong();
    /** Density evaluations of the memoised scans, plans that produced a stream and lattice points they used. */
    final AtomicLong evaluations = new AtomicLong();
    final AtomicLong streamPlans = new AtomicLong();
    final AtomicLong streamPoints = new AtomicLong();
    final AtomicLong otherPoints = new AtomicLong();
    final AtomicLong chunkNanos = new AtomicLong();
    /** Bank decorations (see {@code StreamBanks}): planned, placed per kind, and skipped by the world check. */
    final AtomicLong bankPlanned = new AtomicLong();
    final AtomicLong bankPebbles = new AtomicLong();
    final AtomicLong bankSedge = new AtomicLong();
    final AtomicLong bankMoss = new AtomicLong();
    final AtomicLong bankSkipped = new AtomicLong();

    private StreamCache(ServerLevel level, ChunkGenerator generator, StreamPlanner.Params params) {
        this.level = level;
        this.generator = generator;
        this.random = level.getChunkSource().randomState();
        this.params = params;
    }

    /** The cache for this level and parameters; replaces that level's previous one when either changed. */
    public static StreamCache of(ServerLevel level, ChunkGenerator generator, StreamPlanner.Params params) {
        StreamCache cache = CACHES.get(level);
        if (cache != null && cache.matches(level, generator, params)) return cache;
        synchronized (StreamCache.class) {
            cache = CACHES.get(level);
            if (cache == null || !cache.matches(level, generator, params)) {
                cache = new StreamCache(level, generator, params);
                CACHES.put(level, cache);
            }
            return cache;
        }
    }

    /** The cache of this level, if streams were planned there since the server started. */
    public static StreamCache current(ServerLevel level) {
        return CACHES.get(level);
    }

    /** Drops every cached value (server stop). */
    public static void clear() {
        CACHES.clear();
    }

    private boolean matches(ServerLevel level, ChunkGenerator generator, StreamPlanner.Params params) {
        return this.level == level && this.generator == generator && this.params.equals(params)
                && this.random == level.getChunkSource().randomState();
    }

    public StreamPlanner.Params params() {
        return params;
    }

    public ServerLevel level() {
        return level;
    }

    /** The terrain height of the stream sampler at any column (cached; debug surveys). */
    int terrainHeight(int x, int z) {
        return sampleHeight(x, z);
    }

    private int sampleHeight(int x, int z) {
        long key = StreamPlanner.key(x, z);
        Integer known = heights.get(key);
        if (known != null) return known;
        long start = System.nanoTime();
        int height = memoHeight(x, z);
        sampleNanos.addAndGet(System.nanoTime() - start);
        samples.incrementAndGet();
        heights.put(key, height);
        return height;
    }

    /**
     * The y of the top of the aquifer water standing on the ground of the column, or {@link StreamPlanner#NO_WATER}.
     * Pure in the seed (cached; computing it twice gives the same value).
     */
    int lakeLevel(int x, int z) {
        long key = StreamPlanner.key(x, z);
        Integer known = lakes.get(key);
        if (known != null) return known;
        long start = System.nanoTime();
        int top = StreamPlanner.NO_WATER;
        if (generator instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator noise) {
            LakeProbe lakeProbe = probe;
            if (lakeProbe == null) {
                synchronized (this) {
                    lakeProbe = probe;
                    if (lakeProbe == null) {
                        var settings = noise.generatorSettings().value();
                        lakeProbe = LakeProbe.create(random, settings, settings.noiseSettings().clampToHeightAccessor(level));
                        probe = lakeProbe;
                    }
                }
            }
            StreamDensity density = densities.poll();
            if (density == null) density = new StreamDensity(random.router().finalDensity());
            try {
                // Linear in y between noise cell corners, as the generator interpolates (x and z are lattice
                // points, which are cell corners), so the ground matches densityHeight.
                StreamDensity memo = density;
                int cell = noise.generatorSettings().value().noiseSettings().getCellHeight();
                top = lakeProbe.waterTop(x, z, sampleHeight(x, z), (px, py, pz) -> {
                    int y0 = Math.floorDiv(py, cell) * cell;
                    double low = memo.compute(px, y0, pz);
                    if (py == y0) return low;
                    double t = (py - y0) / (double) cell;
                    return low + (memo.compute(px, y0 + cell, pz) - low) * t;
                });
            } finally {
                densities.offer(density);
            }
        }
        lakeNanos.addAndGet(System.nanoTime() - start);
        lakeQueries.incrementAndGet();
        if (top != StreamPlanner.NO_WATER) {
            lakeFound.incrementAndGet();
            if (lakeSamples.size() < 512) lakeSamples.add(new int[] {x, z, top});
        }
        lakes.put(key, top);
        return top;
    }

    /** The vanilla answer (a full noise column, about 5 ms): reference for {@link #compare}. */
    int exactHeight(int x, int z) {
        return generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
    }

    /**
     * {@link #densityHeight} with a memoised density copy from the pool: the same evaluations as the plain router,
     * so the same height, but the climate splines are computed once per column instead of once per sample.
     */
    private int memoHeight(int x, int z) {
        StreamDensity density = densities.poll();
        if (density == null) density = new StreamDensity(random.router().finalDensity());
        try {
            StreamDensity memo = density;
            int[] count = {0};
            int height = densityHeight(x, z, (px, py, pz) -> {
                count[0]++;
                return memo.compute(px, py, pz);
            });
            evaluations.addAndGet(count[0]);
            return height;
        } finally {
            densities.offer(density);
        }
    }

    /** The router's final density at one point, evaluated without any memo (reference for {@link #compare}). */
    private double plainDensity(int x, int y, int z) {
        return random.router().finalDensity().compute(new DensityFunction.SinglePointContext(x, y, z));
    }

    @FunctionalInterface
    private interface Density {
        double at(int x, int y, int z);
    }

    /**
     * Height of the terrain surface (first non-solid block above the top solid one) from the final density
     * alone. The chunk generator interpolates the density linearly between noise cell corners, so on cell
     * corners in x and z (the planner lattice, multiples of 4) the surface lies exactly where the line between
     * the two corner values around the zero crossing changes sign. The scan starts at a fixed height, so the
     * result depends on x and z only; it walks down in two-cell steps while in air, or up while solid. It can
     * differ from {@link #exactHeight} where terrain overhangs the start height or where a cave opens at the
     * start height inside a peak; {@code /jonacraft_terra streams} reports the measured difference.
     */
    private int densityHeight(int x, int z, Density density) {
        int cell = generator instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator noise
                ? noise.generatorSettings().value().noiseSettings().getCellHeight() : 8;
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();
        int y = minY + Math.floorDiv(START_Y - minY, cell) * cell;
        double d = density.at(x, y, z);
        if (d > 0) {
            while (y + cell < maxY) {
                double above = density.at(x, y + cell, z);
                if (above <= 0) return crossing(y, d, above, cell);
                y += cell;
                d = above;
            }
            return maxY;
        }
        while (y - 2 * cell >= minY) {
            double below = density.at(x, y - 2 * cell, z);
            if (below > 0) {
                double middle = density.at(x, y - cell, z);
                return middle > 0 ? crossing(y - cell, middle, d, cell) : crossing(y - 2 * cell, below, middle, cell);
            }
            y -= 2 * cell;
            d = below;
        }
        return minY;
    }

    /** First non-solid block above {@code y0} when density falls linearly from {@code solid > 0} to {@code air <= 0}. */
    private static int crossing(int y0, double solid, double air, int cell) {
        double t = solid / (solid - air) * cell;
        return y0 + Math.max(1, Math.min(cell, (int) Math.ceil(t)));
    }

    /** Maximum and mean absolute difference between the fast and the vanilla height on a lattice grid. */
    String compare(int centreX, int centreZ, int count) {
        int side = Math.max(1, (int) Math.sqrt(count));
        int max = 0, worstX = 0, worstZ = 0, unequal = 0;
        long sum = 0, fastNanos = 0, exactNanos = 0, plainNanos = 0;
        for (int i = 0; i < side * side; i++) {
            int x = Math.floorDiv(centreX, 4) * 4 + (i % side - side / 2) * 36;
            int z = Math.floorDiv(centreZ, 4) * 4 + (i / side - side / 2) * 36;
            long t0 = System.nanoTime();
            int plain = densityHeight(x, z, this::plainDensity);
            long t1 = System.nanoTime();
            plainNanos += t1 - t0;
            int fast = memoHeight(x, z);
            fastNanos += System.nanoTime() - t1;
            if (fast != plain) unequal++;
            long te = System.nanoTime();
            int exact = exactHeight(x, z);
            exactNanos += System.nanoTime() - te;
            int diff = Math.abs(fast - exact);
            sum += diff;
            if (diff > max) {
                max = diff;
                worstX = x;
                worstZ = z;
            }
        }
        int n = side * side;
        return String.format("height check: %d lattice points, max diff %d (at %d %d), mean diff %.3f;"
                        + " fast %.3f ms (memoised; %d differ from the unmemoised scan, %.3f ms), vanilla %.3f ms per point",
                n, max, worstX, worstZ, sum / (double) n, fastNanos / 1e6 / n, unequal, plainNanos / 1e6 / n,
                exactNanos / 1e6 / n);
    }

    /**
     * Tuning experiment: plans the spring cells whose spring lies in the rectangle with other parameters and
     * bounds (heights and lake answers come from the shared caches; the streams are neither cached nor written).
     * Stops planning new cells at the deadline ({@link System#nanoTime}) and says so.
     */
    String tune(int x0, int z0, int x1, int z1, StreamPlanner.Params params, StreamPlanner.Bounds bounds, long deadline) {
        java.util.Map<String, Integer> ends = new java.util.TreeMap<>();
        int found = 0, tarns = 0, notches = 0;
        long nanos = 0, samplesBefore = samples.get();
        List<String> lakeMouths = new ArrayList<>();
        StreamPlanner.Terrain terrain = new StreamPlanner.Terrain() {
            @Override public int surface(int x, int z) {
                return sampleHeight(x, z);
            }

            @Override public int water(int x, int z) {
                return lakeLevel(x, z);
            }
        };
        int cells = 0;
        boolean complete = true;
        tuning:
        for (int cx = StreamPlanner.cell(x0, params); cx <= StreamPlanner.cell(x1, params); cx++) {
            for (int cz = StreamPlanner.cell(z0, params); cz <= StreamPlanner.cell(z1, params); cz++) {
                if (System.nanoTime() - deadline > 0) {
                    complete = false;
                    break tuning;
                }
                long start = System.nanoTime();
                StreamPlanner.Stream stream = StreamPlanner.plan(level.getSeed(), cx, cz, params, terrain, bounds);
                nanos += System.nanoTime() - start;
                cells++;
                if (stream == null || stream.springX() < x0 || stream.springX() > x1 || stream.springZ() < z0
                        || stream.springZ() > z1) {
                    continue;
                }
                found++;
                ends.merge(stream.end().name(), 1, Integer::sum);
                if (stream.end() == StreamPlanner.End.LAKE && lakeMouths.size() < 6) {
                    lakeMouths.add(stream.mouth().x() + " " + stream.mouth().water() + " " + stream.mouth().z());
                }
                tarns += stream.tarns();
                notches += stream.notches();
            }
        }
        return String.format("%s%d springs, ends %s, %d tarns, %d notches; %d cells in %.1f ms (%d new noise samples);"
                        + " lake mouths %s", complete ? "" : "INCOMPLETE (time budget used up) ", found, ends, tarns,
                notches, cells, nanos / 1e6, samples.get() - samplesBefore, lakeMouths);
    }

    /**
     * The spring cells: planned once however many worker threads ask at the same time (every chunk of a fresh area
     * needs the same few hundred cells), and split between the threads that wait for them.
     */
    private final CooperativeCells<Optional<StreamPlanner.Stream>> cells = new CooperativeCells<>(streams::get,
            key -> plan(StreamPlanner.keyX(key), StreamPlanner.keyZ(key), key));

    /** The stream of one spring cell (planned on first use; waits for another thread that is planning it). */
    public Optional<StreamPlanner.Stream> stream(int cellX, int cellZ) {
        return cells.get(StreamPlanner.key(cellX, cellZ));
    }

    /** Cells that another thread was planning when this one asked (debug statistics). */
    long sharedCells() {
        return cells.shared();
    }

    private Optional<StreamPlanner.Stream> plan(int cellX, int cellZ, long key) {
        long start = System.nanoTime();
        int[] points = {0};
        StreamPlanner.Terrain counted = new StreamPlanner.Terrain() {
            @Override public int surface(int x, int z) {
                points[0]++;
                return sampleHeight(x, z);
            }

            @Override public int water(int x, int z) {
                return lakeLevel(x, z);
            }
        };
        Optional<StreamPlanner.Stream> planned = Optional.ofNullable(
                StreamPlanner.plan(level.getSeed(), cellX, cellZ, params, counted));
        planNanos.addAndGet(System.nanoTime() - start);
        plans.incrementAndGet();
        if (planned.isPresent()) {
            streamPlans.incrementAndGet();
            streamPoints.addAndGet(points[0]);
        } else {
            otherPoints.addAndGet(points[0]);
        }
        streams.put(key, planned);
        return planned;
    }

    /**
     * True where a tree must not replace the block: a water block in a column of a planned stream of the world
     * whose streams this cache plans. The planned columns are a pure function of the seed (blocked columns near
     * structures included, which only spares a few leaves there), so the answer for a stream cell does not depend
     * on which chunk generates first: a tree that decorates after the stream finds the water and leaves it alone;
     * a tree that comes first finds no water there yet, and the stream overwrites its own cells when its chunk
     * runs the feature. Reads nothing but the block itself. Only during world generation ({@link WorldGenRegion}).
     */
    public static boolean guardsWater(LevelSimulatedReader reader, BlockPos pos) {
        // World generation only: a sapling or bone meal on the server thread (a ServerLevel) behaves as in vanilla
        // and never plans streams there.
        if (!(reader instanceof WorldGenRegion region)) return false;
        StreamCache cache = CACHES.get(region.getLevel());
        if (cache == null) return false;
        if (!reader.isStateAtPosition(pos, state -> state.is(Blocks.WATER))) return false;
        return cache.plannedColumn(pos.getX(), pos.getZ());
    }

    /** Whether any planned stream has a water column at x/z (cached per chunk). */
    public boolean plannedColumn(int x, int z) {
        int chunkX = x >> 4, chunkZ = z >> 4;
        long chunk = StreamPlanner.key(chunkX, chunkZ);
        LongSet columns = chunkColumns.get(chunk);
        if (columns == null) {
            int x0 = chunkX << 4, z0 = chunkZ << 4;
            columns = new LongOpenHashSet();
            for (StreamPlanner.Stream stream : streamsIn(x0, z0, x0 + 15, z0 + 15)) {
                for (StreamPlanner.Column column : stream.columns()) {
                    if (column.x() >> 4 == chunkX && column.z() >> 4 == chunkZ) {
                        columns.add(StreamPlanner.key(column.x(), column.z()));
                    }
                }
            }
            chunkColumns.put(chunk, columns);
        }
        return columns.contains(StreamPlanner.key(x, z));
    }

    /** Every stream with a column in the block rectangle (inclusive), in a fixed cell order. */
    public List<StreamPlanner.Stream> streamsIn(int x0, int z0, int x1, int z1) {
        int reach = params.reach();
        int cx0 = StreamPlanner.cell(x0 - reach, params), cx1 = StreamPlanner.cell(x1 + reach, params);
        int cz0 = StreamPlanner.cell(z0 - reach, params), cz1 = StreamPlanner.cell(z1 + reach, params);
        long[] keys = new long[(cx1 - cx0 + 1) * (cz1 - cz0 + 1)];
        int n = 0;
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) keys[n++] = StreamPlanner.key(cx, cz);
        }
        // A fresh area has hundreds of cold cells (the first chunk of a world, or a chunk at the edge of the
        // explored area), which one thread plans in about half a second: helper threads share them.
        List<StreamPlanner.Stream> found = new ArrayList<>();
        for (Optional<StreamPlanner.Stream> cell : cells.getAll(keys, StreamCache::helperPool, HELPERS, HELP_CELLS_EACH)) {
            cell.filter(s -> s.overlaps(x0, z0, x1, z1)).ifPresent(found::add);
        }
        return found;
    }

    /**
     * Helper threads asked to share one chunk's cold cells (at most five, at most half the processors; 0 with
     * {@code -Djonacraft.terra.streamHelpers=0}, which plans every cell on the asking thread as before), and the
     * cells one helper must be worth.
     */
    private static final int HELPERS = Math.max(0, Math.min(8, Integer.getInteger("jonacraft.terra.streamHelpers",
            Math.max(1, Math.min(5, Runtime.getRuntime().availableProcessors() / 2 - 1)))));
    private static final int HELP_CELLS_EACH = 12;
    private static volatile java.util.concurrent.ExecutorService helperPool;

    /** Daemon threads that exist only while a chunk waits for cold cells (they time out when idle). */
    private static java.util.concurrent.ExecutorService helperPool() {
        java.util.concurrent.ExecutorService pool = helperPool;
        if (pool == null) {
            synchronized (StreamCache.class) {
                pool = helperPool;
                if (pool == null) {
                    java.util.concurrent.atomic.AtomicInteger number = new java.util.concurrent.atomic.AtomicInteger();
                    var executor = new java.util.concurrent.ThreadPoolExecutor(Math.max(1, HELPERS), Math.max(1, HELPERS), 20,
                            java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.LinkedBlockingQueue<>(),
                            task -> {
                                Thread thread = new Thread(task, "JonaCraft-StreamPlanner-" + number.incrementAndGet());
                                thread.setDaemon(true);
                                return thread;
                            });
                    executor.allowCoreThreadTimeOut(true);
                    helperPool = pool = executor;
                }
            }
        }
        return pool;
    }

    /** Streams found before a deadline ({@link System#nanoTime}); {@code complete} is false if it ran out. */
    public record Found(List<StreamPlanner.Stream> streams, boolean complete) {}

    /** Like {@link #streamsIn(int, int, int, int)}, but stops planning new cells at the deadline (debug commands). */
    public Found streamsIn(int x0, int z0, int x1, int z1, long deadline) {
        int reach = params.reach();
        List<StreamPlanner.Stream> found = new ArrayList<>();
        for (int cx = StreamPlanner.cell(x0 - reach, params); cx <= StreamPlanner.cell(x1 + reach, params); cx++) {
            for (int cz = StreamPlanner.cell(z0 - reach, params); cz <= StreamPlanner.cell(z1 + reach, params); cz++) {
                if (deadline != Long.MAX_VALUE && System.nanoTime() - deadline > 0) return new Found(found, false);
                stream(cx, cz).filter(s -> s.overlaps(x0, z0, x1, z1)).ifPresent(found::add);
            }
        }
        return new Found(found, true);
    }
}
