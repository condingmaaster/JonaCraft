package io.github.codingjona.jonacraft.wildlife;

import java.util.ArrayList;
import java.util.List;

/**
 * Bounded search for drinking spots, shared by deer, wild wolves and farm animals. No Minecraft types: the adapter
 * answers four questions about blocks through {@link Probe}.
 *
 * <p>A drinking spot is a walkable feet cell next to water whose surface lies at most one block below the ground the
 * animal stands on (the water block is one or two blocks below the feet). Mountain streams in the Highlands are
 * narrow columns of plain water with steps; they qualify like lake shores do.
 *
 * <p>The search is a sweep of fixed probe columns on rings around the point where it started, nearest ring first,
 * a capped number of probes per decision. Probe spacing on a ring is about {@link #PROBE_SPACING} blocks, and every
 * ring is rotated by the golden angle plus an individual phase, so herd members sweep different columns and a narrow
 * stream crossing the rings is hit on some ring. One probe costs one loaded check, one heightmap read and one fluid
 * read; a water hit costs at most four neighbour tests more. A sweep that ends without a hit waits
 * {@link #EXHAUSTED_WAIT_TICKS} before it starts again; a spot that turned out unreachable is not offered again by
 * this sweep, and further attempts back off exponentially ({@link #backoff(int)}).
 */
public final class WaterSearch {
    /** Ring radii run 1, 2, 4, ... MAX_RADIUS (step 2 after the first two). */
    public static final int MAX_RADIUS = 32;
    public static final double PROBE_SPACING = 4.0;
    public static final int MIN_RING_PROBES = 8;
    /** Probe columns per decision; the whole sweep (radius 32) is about 450 columns. */
    public static final int DEFAULT_PROBES = 24;
    /**
     * Block reads one decision may spend in total: a heightmap read (1), a fluid read (1) and a standability test
     * (3 block reads) are counted wherever they happen, the neighbour tests of {@link #drinkSpotNear} included. The
     * sweep stops before a column that could exceed it, so the bound is hard.
     */
    public static final int MAX_READS = 160;
    public static final int READ_SURFACE = 1, READ_WATER = 1, READ_STANDABLE = 3;
    /** Most reads one water hit costs: surface + fluid for the column, then four neighbours (5 each). */
    public static final int COLUMN_READS = READ_SURFACE + READ_WATER + 4 * (READ_SURFACE + READ_WATER + READ_STANDABLE);
    /** Walkable bank cells of the same water tried after a failed path (per water). */
    public static final int MAX_ALT_TRIES = 3;
    /** Columns around the failed water block that are looked at for other bank cells (Chebyshev radius). */
    public static final int ALT_RADIUS = 3;
    /** Downhill legs: length, least drop worth walking for, legs per episode. */
    public static final int DOWNHILL_LEG = 14;
    public static final int DOWNHILL_LOOK = 3 * DOWNHILL_LEG;
    public static final int DOWNHILL_MIN_DROP = 2;
    public static final int DOWNHILL_MAX_LEGS = 4;
    /** After a leg the sweep looks only this far around the new place. */
    public static final int RELOCATED_RADIUS = 16;
    /** Water columns further above or below the feet than this are ignored (cliff bottoms, lakes far below). */
    public static final int MAX_VERTICAL = 8;
    /** A sweep restarts from a new origin once the animal is this far from where it began. */
    public static final double RESET_DISTANCE = 12.0;
    public static final long EXHAUSTED_WAIT_TICKS = 1200;
    public static final long BASE_BACKOFF_TICKS = 200;
    public static final long MAX_BACKOFF_TICKS = 4800;
    /** Unreachable spots remembered per sweep (never offered again until the sweep moves on). */
    public static final int FAILED_CAP = 4;
    /** Water records saved per animal. */
    public static final int SAVED_CAP = 3;
    /**
     * Water beyond the mob's path range (follow range) only gets a partial path. Such a path is walked as a leg
     * when it ends at least this much closer; a fresh path is asked for at its end.
     */
    public static final double LEG_GAIN = 6.0;
    /** Water this close to the path range counts as "beyond" it (the search region ends a little short). */
    public static final double LEG_RANGE_MARGIN = 4.0;
    public static final int MAX_LEGS = 4;

    /** What to do with a path to a water stand cell. */
    public enum PathVerdict { REACH, LEG, UNREACHABLE }

    /**
     * A complete path reaches the water; a partial one is a leg only when the water lies beyond the path range and
     * the path ends at least {@link #LEG_GAIN} closer, and only for {@link #MAX_LEGS} legs; anything else means
     * unreachable (a fence, a glass ring, a cliff: the partial path then ends no closer, or the water is in range).
     */
    public static PathVerdict pathVerdict(boolean exists, boolean reaches, double distance, double endToTarget,
                                          double range, int legsDone) {
        if (!exists) return PathVerdict.UNREACHABLE;
        if (reaches) return PathVerdict.REACH;
        if (legsDone >= MAX_LEGS || !(distance >= range - LEG_RANGE_MARGIN) || !(endToTarget <= distance - LEG_GAIN)) {
            return PathVerdict.UNREACHABLE;
        }
        return PathVerdict.LEG;
    }

    private static final double GOLDEN_ANGLE = Math.PI * (3.0 - Math.sqrt(5.0));
    private static final int[] RADII;
    private static final int[] RING_START;
    private static final int TOTAL;
    private static final int[][] NEIGHBOURS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    static {
        List<Integer> radii = new ArrayList<>();
        radii.add(1);
        for (int r = 2; r <= MAX_RADIUS; r += 2) radii.add(r);
        RADII = radii.stream().mapToInt(Integer::intValue).toArray();
        RING_START = new int[RADII.length + 1];
        int total = 0;
        for (int i = 0; i < RADII.length; i++) {
            RING_START[i] = total;
            total += ringProbes(RADII[i]);
        }
        RING_START[RADII.length] = total;
        TOTAL = total;
    }

    /** Block questions the adapter answers; every method must stay inside loaded chunks. */
    public interface Probe {
        boolean loaded(int x, int z);
        /** Y of the first free cell above the top motion-blocking block or fluid of the column (leaves ignored). */
        int surface(int x, int z);
        boolean water(int x, int y, int z);
        /** Solid ground below, no fluid and room for body and head at the feet cell. */
        boolean standable(int x, int y, int z);
    }

    private WaterSearch() {}

    public static int ringProbes(int radius) {
        return Math.max(MIN_RING_PROBES, (int) Math.ceil(2 * Math.PI * radius / PROBE_SPACING));
    }

    /** Number of probes of one full sweep up to {@link #MAX_RADIUS}. */
    public static int totalProbes() { return TOTAL; }

    /** Probes of a sweep limited to {@code maxRadius} (farm animals search only their pen's surroundings). */
    public static int totalProbes(int maxRadius) {
        int n = 0;
        for (int i = 0; i < RADII.length && RADII[i] <= maxRadius; i++) n += ringProbes(RADII[i]);
        return n;
    }

    /** Horizontal offset {dx, dz} of probe {@code index} for an individual {@code phase}; nearest rings first. */
    public static int[] offset(int index, long phase) {
        int i = Math.floorMod(index, TOTAL);
        int ring = 0;
        while (RING_START[ring + 1] <= i) ring++;
        int r = RADII[ring];
        int count = RING_START[ring + 1] - RING_START[ring];
        double unitPhase = (phase >>> 11) * 0x1.0p-53;
        double angle = 2 * Math.PI * ((i - RING_START[ring]) / (double) count + unitPhase) + ring * GOLDEN_ANGLE;
        return new int[] {(int) Math.round(Math.cos(angle) * r), (int) Math.round(Math.sin(angle) * r)};
    }

    /** True when water at {@code waterY} can be reached by an animal standing with its feet at {@code feetY}. */
    public static boolean drinkable(int feetY, int waterY) {
        return waterY == feetY - 1 || waterY == feetY - 2;
    }

    /** A walkable feet cell next to the water block, or null. At most four neighbour columns are tested. */
    public static Spot drinkSpotNear(Probe probe, int wx, int wy, int wz) {
        for (int[] n : NEIGHBOURS) {
            int x = wx + n[0], z = wz + n[1];
            if (!probe.loaded(x, z)) continue;
            int feet = probe.surface(x, z);
            // The neighbour's top is water itself: not a shore.
            if (probe.water(x, feet - 1, z)) continue;
            if (drinkable(feet, wy) && probe.standable(x, feet, z)) return new Spot(x, feet, z);
        }
        return null;
    }

    /** The water block {x, y, z} next to a feet cell (one or two blocks down), or null. At most 8 fluid reads. */
    public static int[] waterBeside(Probe probe, int x, int y, int z) {
        for (int[] n : NEIGHBOURS) {
            int nx = x + n[0], nz = z + n[1];
            if (!probe.loaded(nx, nz)) continue;
            for (int dy = 1; dy <= 2; dy++) {
                if (probe.water(nx, y - dy, nz)) return new int[] {nx, y - dy, nz};
            }
        }
        return null;
    }

    /** Exponential back-off after {@code failures} unreachable spots in a row: 200, 400, ... capped at 4800 ticks. */
    public static long backoff(int failures) {
        if (failures <= 0) return 0L;
        return Math.min(MAX_BACKOFF_TICKS, BASE_BACKOFF_TICKS << Math.min(failures - 1, 5));
    }

    /**
     * Whether a found spot lies inside the home range plus margin. Without a home everything is accepted; a
     * desperate animal (very thirsty) accepts water outside its range and drifts back afterwards.
     */
    public static boolean accept(Spot spot, HomeRange home, double reach, boolean desperate) {
        return spot != null && (home == null || desperate || home.distanceTo(spot.x() + 0.5, spot.z() + 0.5) <= reach);
    }

    /** Counts the block reads of a probe by the unit costs above; loaded-chunk tests are free (no block read). */
    private static final class Meter implements Probe {
        private final Probe inner;
        int reads;

        Meter(Probe inner) { this.inner = inner; }

        @Override public boolean loaded(int x, int z) { return inner.loaded(x, z); }
        @Override public int surface(int x, int z) { reads += READ_SURFACE; return inner.surface(x, z); }
        @Override public boolean water(int x, int y, int z) { reads += READ_WATER; return inner.water(x, y, z); }
        @Override public boolean standable(int x, int y, int z) { reads += READ_STANDABLE; return inner.standable(x, y, z); }
    }

    /**
     * Other walkable bank cells around the water block (wx, wy, wz), for when the path to the first one failed:
     * columns within {@link #ALT_RADIUS} (nearest first) whose top is water at about the same level, with their
     * walkable neighbours. Cells in {@code tried} are skipped; up to {@code want} are returned, nearest to (px, pz)
     * first. Reads are capped at {@link #MAX_READS} like a sweep decision.
     */
    public static List<Spot> bankAlternatives(Probe probe, int wx, int wy, int wz, int px, int pz, List<Spot> tried,
                                              int want) {
        List<Spot> out = new ArrayList<>();
        Meter m = new Meter(probe);
        for (int ring = 0; ring <= ALT_RADIUS && out.size() < want; ring++) {
            for (int dx = -ring; dx <= ring && out.size() < want; dx++) {
                for (int dz = -ring; dz <= ring && out.size() < want; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    if (m.reads + COLUMN_READS > MAX_READS) return sortedBy(out, px, pz);
                    int x = wx + dx, z = wz + dz;
                    if (!m.loaded(x, z)) continue;
                    int y = m.surface(x, z) - 1;
                    if (Math.abs(y - wy) > 1 || !m.water(x, y, z)) continue;
                    for (int[] n : NEIGHBOURS) {
                        int nx = x + n[0], nz = z + n[1];
                        if (!m.loaded(nx, nz)) continue;
                        int feet = m.surface(nx, nz);
                        if (m.water(nx, feet - 1, nz)) continue;
                        if (!drinkable(feet, y) || !m.standable(nx, feet, nz)) continue;
                        Spot spot = new Spot(nx, feet, nz);
                        if (!out.contains(spot) && (tried == null || !tried.contains(spot)) && out.size() < want) {
                            out.add(spot);
                        }
                    }
                }
            }
        }
        return sortedBy(out, px, pz);
    }

    private static List<Spot> sortedBy(List<Spot> spots, int px, int pz) {
        spots.sort((a, b) -> Double.compare(Math.hypot(a.x() - px, a.z() - pz), Math.hypot(b.x() - px, b.z() - pz)));
        return spots;
    }

    /** The eight compass directions of a downhill leg (dx, dz of unit steps). */
    private static final int[][] COMPASS = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};

    /** Horizontal target of a downhill leg in direction {@code dir} (0..7) from (x, z). */
    public static int[] downhillTarget(int x, int z, int dir) {
        double f = COMPASS[dir][0] != 0 && COMPASS[dir][1] != 0 ? 0.7071 : 1.0;
        return new int[] {x + (int) Math.round(COMPASS[dir][0] * DOWNHILL_LEG * f),
                z + (int) Math.round(COMPASS[dir][1] * DOWNHILL_LEG * f)};
    }

    /**
     * Streams run downhill: of the eight compass directions the one whose ground {@link #DOWNHILL_LOOK} blocks away
     * lies lowest, provided that is at least {@link #DOWNHILL_MIN_DROP} below {@code y} and the ground one leg
     * ({@link #DOWNHILL_LEG}) away is not higher than {@code y}. The first leg's end must lie inside the home range
     * when there is one. Returns -1 when no direction goes down (the lowest point, or a flat plain). Looking
     * three legs ahead keeps a gentle basin floor (a few blocks over sixty) from counting as flat. At
     * most sixteen surface reads; unloaded columns are skipped (an unloaded far column counts as the near one).
     * Ties go to the first direction after rotating by {@code phase}.
     */
    public static int downhillDirection(Probe probe, int x, int y, int z, HomeRange home, double radius, long phase) {
        int best = -1, bestFar = y - DOWNHILL_MIN_DROP + 1;
        int rot = (int) Math.floorMod(phase >>> 5, 8L);
        for (int k = 0; k < 8; k++) {
            int d = (k + rot) & 7;
            int[] near = downhillTarget(x, z, d);
            if (home != null && home.distanceTo(near[0] + 0.5, near[1] + 0.5) > radius) continue;
            if (!probe.loaded(near[0], near[1])) continue;
            int nearY = probe.surface(near[0], near[1]);
            if (nearY > y) continue;
            int farX = x + 3 * (near[0] - x), farZ = z + 3 * (near[1] - z);
            int farY = probe.loaded(farX, farZ) ? probe.surface(farX, farZ) : nearY;
            if (farY < bestFar) {
                bestFar = farY;
                best = d;
            }
        }
        return best;
    }

    /** Per-animal sweep state: transient, cheap, bounded. */
    public static final class Sweep {
        private final int maxRadius;
        private final int limit;
        private boolean active;
        private int originX, originZ;
        private int cursor;
        private int failures;
        private long retryAt = Long.MIN_VALUE;
        private final Spot[] failed = new Spot[FAILED_CAP];
        private int failedNext;
        private long probes;
        private long found;
        private long sweeps;
        private int activeLimit;
        private boolean exhausted;
        private int lastReads, peakReads;
        private long readsTotal;

        public Sweep() { this(MAX_RADIUS); }

        public Sweep(int maxRadius) {
            this.maxRadius = Math.max(1, Math.min(MAX_RADIUS, maxRadius));
            this.limit = totalProbes(this.maxRadius);
            this.activeLimit = this.limit;
        }

        /** True while a back-off (after failures or an empty sweep) is running. */
        public boolean waiting(long now) { return now < retryAt; }

        /**
         * Tests up to {@code budget} probe columns around (x, z) and returns the first acceptable drinking spot, or
         * null. Restarts the sweep when the animal has moved {@link #RESET_DISTANCE} from its origin.
         */
        public Spot step(Probe probe, int x, int y, int z, long phase, int budget, long now, HomeRange home,
                         double reach, boolean desperate) {
            lastReads = 0;
            if (waiting(now)) return null;
            if (!active || Math.hypot(x - originX, z - originZ) > RESET_DISTANCE) {
                active = true;
                originX = x;
                originZ = z;
                cursor = 0;
                sweeps++;
                exhausted = false;
            }
            Meter m = new Meter(probe);
            try {
                for (int n = 0; n < Math.max(0, budget); n++) {
                    if (cursor >= activeLimit) {
                        // Nothing within reach: rest the search for a while, then begin again from wherever it stands.
                        active = false;
                        exhausted = true;
                        activeLimit = limit;
                        retryAt = now + EXHAUSTED_WAIT_TICKS;
                        return null;
                    }
                    // Hard read bound: stop before a column that could push this decision over the cap.
                    if (m.reads + COLUMN_READS > MAX_READS) return null;
                    int[] d = offset(cursor++, phase);
                    int cx = originX + d[0], cz = originZ + d[1];
                    probes++;
                    if (!m.loaded(cx, cz)) continue;
                    int wy = m.surface(cx, cz) - 1;
                    if (Math.abs(wy - y) > MAX_VERTICAL || !m.water(cx, wy, cz)) continue;
                    Spot spot = drinkSpotNear(m, cx, wy, cz);
                    if (spot == null || isFailed(spot) || !accept(spot, home, reach, desperate)) continue;
                    found++;
                    return spot;
                }
                return null;
            } finally {
                lastReads = m.reads;
                readsTotal += m.reads;
                if (m.reads > peakReads) peakReads = m.reads;
            }
        }

        /** The last sweep ended without water and the next one has not started: the area around is dry. */
        public boolean dry() { return exhausted; }

        /**
         * The animal moved on (a downhill leg): drop the wait and the dry state and sweep only
         * {@link #RELOCATED_RADIUS} around the new place. Failed spots stay listed.
         */
        public void relocated() {
            exhausted = false;
            active = false;
            activeLimit = Math.min(limit, totalProbes(RELOCATED_RADIUS));
            retryAt = Long.MIN_VALUE;
        }

        public int lastReads() { return lastReads; }
        public int peakReads() { return peakReads; }
        public long readsTotal() { return readsTotal; }

        /** The spot could not be reached: never offer it again in this sweep and back off further attempts. */
        public void failed(Spot spot, long now) {
            failures++;
            retryAt = now + backoff(failures);
            if (spot != null && !isFailed(spot)) {
                failed[failedNext] = spot;
                failedNext = (failedNext + 1) % FAILED_CAP;
            }
        }

        /** A drink succeeded: back-off and failure list are cleared. */
        public void succeeded() {
            failures = 0;
            retryAt = Long.MIN_VALUE;
            exhausted = false;
            activeLimit = limit;
            java.util.Arrays.fill(failed, null);
        }

        public boolean isFailed(Spot spot) {
            for (Spot s : failed) if (spot.equals(s)) return true;
            return false;
        }

        public int cursor() { return cursor; }
        public int limit() { return limit; }
        public int failures() { return failures; }
        public long retryAt() { return retryAt; }
        /** Ticks until the next search may run; 0 when none is pending (no overflow on the initial value). */
        public long backoffLeft(long now) { return retryAt > now ? retryAt - now : 0L; }
        public long probes() { return probes; }
        public long found() { return found; }
        public long sweeps() { return sweeps; }
    }

    // ---- Saved water records -------------------------------------------------------------------------------------

    /** One saved water memory: a drinking spot, when it was last used, and how sure the animal is about it. */
    public record Known(int x, int y, int z, long tick, float confidence) {}

    /** Packs up to {@link #SAVED_CAP} records into an int array (x, y, z, confidence bits, tick high, tick low). */
    public static int[] encode(List<Known> known) {
        int n = known == null ? 0 : Math.min(SAVED_CAP, known.size());
        int[] out = new int[n * 6];
        for (int i = 0; i < n; i++) {
            Known k = known.get(i);
            out[i * 6] = k.x();
            out[i * 6 + 1] = k.y();
            out[i * 6 + 2] = k.z();
            out[i * 6 + 3] = Float.floatToIntBits(k.confidence());
            out[i * 6 + 4] = (int) (k.tick() >>> 32);
            out[i * 6 + 5] = (int) k.tick();
        }
        return out;
    }

    /**
     * Reads records back; anything malformed is dropped: wrong length (trailing ints ignored), coordinates outside
     * the world limits or the given height range, NaN or out-of-range confidence, a tick in the future (clamped to
     * {@code now}). At most {@link #SAVED_CAP} records.
     */
    public static List<Known> decode(int[] data, int minY, int maxY, long now) {
        List<Known> out = new ArrayList<>();
        if (data == null) return out;
        for (int i = 0; i + 5 < data.length && out.size() < SAVED_CAP; i += 6) {
            int x = data[i], y = data[i + 1], z = data[i + 2];
            float c = Float.intBitsToFloat(data[i + 3]);
            long tick = ((long) data[i + 4] << 32) | (data[i + 5] & 0xFFFFFFFFL);
            if (!HomeRange.validXZ(x, z) || y < minY || y > maxY) continue;
            if (!(c > 0f) || c > 1f) continue;
            out.add(new Known(x, y, z, Math.min(tick, now), c));
        }
        return out;
    }
}
