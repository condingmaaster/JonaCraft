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

        public Sweep() { this(MAX_RADIUS); }

        public Sweep(int maxRadius) {
            this.maxRadius = Math.max(1, Math.min(MAX_RADIUS, maxRadius));
            this.limit = totalProbes(this.maxRadius);
        }

        /** True while a back-off (after failures or an empty sweep) is running. */
        public boolean waiting(long now) { return now < retryAt; }

        /**
         * Tests up to {@code budget} probe columns around (x, z) and returns the first acceptable drinking spot, or
         * null. Restarts the sweep when the animal has moved {@link #RESET_DISTANCE} from its origin.
         */
        public Spot step(Probe probe, int x, int y, int z, long phase, int budget, long now, HomeRange home,
                         double reach, boolean desperate) {
            if (waiting(now)) return null;
            if (!active || Math.hypot(x - originX, z - originZ) > RESET_DISTANCE) {
                active = true;
                originX = x;
                originZ = z;
                cursor = 0;
                sweeps++;
            }
            for (int n = 0; n < Math.max(0, budget); n++) {
                if (cursor >= limit) {
                    // Nothing within reach: rest the search for a while, then begin again from wherever it stands.
                    active = false;
                    retryAt = now + EXHAUSTED_WAIT_TICKS;
                    return null;
                }
                int[] d = offset(cursor++, phase);
                int cx = originX + d[0], cz = originZ + d[1];
                probes++;
                if (!probe.loaded(cx, cz)) continue;
                int wy = probe.surface(cx, cz) - 1;
                if (Math.abs(wy - y) > MAX_VERTICAL || !probe.water(cx, wy, cz)) continue;
                Spot spot = drinkSpotNear(probe, cx, wy, cz);
                if (spot == null || isFailed(spot) || !accept(spot, home, reach, desperate)) continue;
                found++;
                return spot;
            }
            return null;
        }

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
