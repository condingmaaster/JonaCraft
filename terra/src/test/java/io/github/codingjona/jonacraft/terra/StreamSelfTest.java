package io.github.codingjona.jonacraft.terra;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Tests {@link StreamPlanner} on synthetic terrain (no Minecraft): determinism, downhill water levels,
 * connected columns that stay under the ground, bounded reach, and the three ways a stream ends.
 */
public final class StreamSelfTest {
    private static final int SEA = 63;
    private static int checks;
    private static int streams;

    public static void main(String[] args) {
        StreamPlanner.Params params = new StreamPlanner.Params(64, 1.0, 100, 230, 64, 8, 12, SEA);

        // A cone mountain falling to the sea, with ripples so paths are not straight.
        StreamPlanner.Terrain cone = (x, z) -> {
            double distance = Math.sqrt((double) x * x + (double) z * z);
            return (int) Math.round(SEA - 2 + Math.max(0, 200 - distance * 0.45) + 3 * Math.sin(x * 0.07) * Math.cos(z * 0.05));
        };
        int ends = 0;
        for (int cx = -6; cx <= 6; cx++) {
            for (int cz = -6; cz <= 6; cz++) {
                StreamPlanner.Stream stream = StreamPlanner.plan(20261219L, cx, cz, params, cone);
                if (stream == null) continue;
                verify(stream, params, cone);
                check(stream.equals(StreamPlanner.plan(20261219L, cx, cz, params, cone)), "deterministic plan");
                if (stream.end() == StreamPlanner.End.WATER) ends++;
            }
        }
        check(streams >= 20, "cone has streams: " + streams);
        check(ends > 0, "some streams reach the sea");
        check(!same(params, cone, 1L, 2L), "the seed moves the springs");

        // Flat land: no slope, no stream.
        StreamPlanner.Terrain flat = (x, z) -> 150;
        for (int cx = -3; cx <= 3; cx++) {
            for (int cz = -3; cz <= 3; cz++) check(StreamPlanner.plan(5L, cx, cz, params, flat) == null, "flat: none");
        }
        // Too low for springs: below min_spring_y nothing starts.
        StreamPlanner.Terrain low = (x, z) -> 80 + (x & 7);
        for (int cx = -3; cx <= 3; cx++) check(StreamPlanner.plan(5L, cx, 0, params, low) == null, "low: none");

        // A high bowl: streams run down its sides and stop in a pond at the bottom (no water level reached).
        StreamPlanner.Terrain bowl = (x, z) -> (int) Math.round(150 + Math.sqrt((double) x * x + (double) z * z) * 0.5);
        int ponds = 0;
        for (int cx = -3; cx <= 2; cx++) {
            for (int cz = -3; cz <= 2; cz++) {
                StreamPlanner.Stream stream = StreamPlanner.plan(9L, cx, cz, params, bowl);
                if (stream == null) continue;
                verify(stream, params, bowl);
                if (stream.end() == StreamPlanner.End.POND) {
                    ponds++;
                    check(stream.columns().size() > stream.centre(), "pond columns added");
                }
            }
        }
        check(ponds > 0, "bowl streams end in ponds");

        // A long even slope: the path stops at the length limit.
        StreamPlanner.Params shortPaths = new StreamPlanner.Params(64, 1.0, 100, 400, 10, 8, 4, SEA);
        StreamPlanner.Terrain ramp = (x, z) -> 300 - x / 2;
        StreamPlanner.Stream ramped = StreamPlanner.plan(3L, 0, 0, shortPaths, ramp);
        check(ramped != null && ramped.end() == StreamPlanner.End.LENGTH, "length limit");
        verify(ramped, shortPaths, ramp);

        List<StreamPlanner.Stream> coneStreams = new java.util.ArrayList<>();
        for (int cx = -6; cx <= 6; cx++) {
            for (int cz = -6; cz <= 6; cz++) {
                StreamPlanner.Stream stream = StreamPlanner.plan(20261219L, cx, cz, params, cone);
                if (stream != null) coneStreams.add(stream);
            }
        }
        columns("cone", coneStreams, 30);
        List<StreamPlanner.Stream> bowlStreams = new java.util.ArrayList<>();
        for (long seed = 1; seed <= 12; seed++) {
            for (int cx = -3; cx <= 2; cx++) {
                for (int cz = -3; cz <= 2; cz++) {
                    StreamPlanner.Stream stream = StreamPlanner.plan(seed, cx, cz, params, bowl);
                    if (stream != null) bowlStreams.add(stream);
                }
            }
        }
        columns("bowl", bowlStreams, 16);

        // The rules the feature codec checks at load time (MountainStreamFeature.Config.validate).
        check(rejected(() -> new StreamPlanner.Params(64, 0.5, 200, 100, 64, 8, 12, SEA)), "spring band min > max");
        check(rejected(() -> new StreamPlanner.Params(64, 0.5, 100, 230, 8, 64, 12, SEA)), "nodes min > max");
        check(rejected(() -> new StreamPlanner.Params(66, 0.5, 100, 230, 64, 8, 12, SEA)), "cell off the lattice");
        check(!rejected(() -> new StreamPlanner.Params(64, 0.45, 100, 230, 64, 8, 12, SEA)), "shipped values pass");

        cache();

        System.out.println("StreamSelfTest passed: " + checks + " checks, " + streams + " streams (synthetic terrain)");
    }

    /**
     * {@link StreamColumns}: chunk by chunk writes of all streams with a pure "structure" predicate that blocks
     * scattered patches and a pure "cold" predicate. Every chunk must decide each column the same way as a
     * window shifted by half a chunk, and the written cells must be stable under the vanilla fluid rules
     * (simulated below), both with every cold surface source frozen to ice and with none frozen.
     */
    private static void columns(String name, List<StreamPlanner.Stream> all, int chunks) {
        java.util.Map<Long, Integer> planned = new java.util.HashMap<>();
        for (StreamPlanner.Stream stream : all) {
            for (StreamPlanner.Column column : stream.columns()) {
                planned.merge(StreamPlanner.key(column.x(), column.z()), column.water(), Math::min);
            }
        }
        // Blocked: 24-block squares on a coarse grid, about one in five, like structures.
        StreamColumns.Blocked blocked = (x, z, water) -> Math.floorMod(Math.floorDiv(x, 24) * 7 + Math.floorDiv(z, 24) * 3, 5) == 0;
        // Cold: 40-block squares, one in three, above y 100 (temperature falls with height).
        StreamColumns.Cold cold = (x, y, z) -> y > 100 && Math.floorMod(Math.floorDiv(x, 40) + 2 * Math.floorDiv(z, 40), 3) == 0;
        int m = StreamColumns.MARGIN;
        java.util.Map<Long, StreamColumns.Water> water = new java.util.HashMap<>();
        java.util.Map<Long, java.util.SortedSet<Integer>> banks = new java.util.HashMap<>();
        for (int chunkX = -chunks; chunkX < chunks; chunkX++) {
            for (int chunkZ = -chunks; chunkZ < chunks; chunkZ++) {
                int x0 = chunkX * 16, z0 = chunkZ * 16;
                StreamColumns.Plan plan = StreamColumns.plan(window(planned, x0 - m, z0 - m, x0 + 15 + m, z0 + 15 + m),
                        blocked, cold, x0, z0, x0 + 15, z0 + 15);
                water.putAll(plan.water());
                banks.putAll(plan.banks());
                for (long key : plan.water().keySet()) {
                    int x = StreamPlanner.keyX(key), z = StreamPlanner.keyZ(key);
                    check(x >= x0 && x <= x0 + 15 && z >= z0 && z <= z0 + 15, "writes stay in the chunk");
                }
            }
        }
        // A window shifted by half a chunk decides every column the same way (generation order is irrelevant).
        int shifted = 0;
        for (int wx = -chunks + 1; wx < chunks - 1; wx += 2) {
            for (int wz = -chunks + 1; wz < chunks - 1; wz += 2) {
                int x0 = wx * 16 + 8, z0 = wz * 16 + 8;
                StreamColumns.Plan plan = StreamColumns.plan(window(planned, x0 - m, z0 - m, x0 + 15 + m, z0 + 15 + m),
                        blocked, cold, x0, z0, x0 + 15, z0 + 15);
                for (var entry : plan.water().entrySet()) {
                    check(entry.getValue().equals(water.get(entry.getKey())), name + ": same water in any window");
                    shifted++;
                }
                plan.banks().forEach((key, value) -> check(value.equals(banks.get(key)), name + ": same banks in any window"));
            }
        }
        int edge = chunks * 16 - 1;
        int blockedColumns = 0;
        for (java.util.Map.Entry<Long, Integer> entry : planned.entrySet()) {
            long key = entry.getKey();
            int x = StreamPlanner.keyX(key), z = StreamPlanner.keyZ(key);
            if (Math.abs(x) >= edge || Math.abs(z) >= edge) continue;
            boolean isBlocked = blocked.test(x, z, entry.getValue());
            if (isBlocked) blockedColumns++;
            check(water.containsKey(key) != isBlocked, "water exactly in planned, unblocked columns");
        }
        Cells cells = new Cells(water, banks, cold);
        int steps = 0, capped = 0, raised = 0, filled = 0, interruptions = 0, frozen = 0;
        for (boolean freeze : new boolean[] {false, true}) {
            cells.freeze = freeze;
            for (java.util.Map.Entry<Long, StreamColumns.Water> entry : water.entrySet()) {
                int x = StreamPlanner.keyX(entry.getKey()), z = StreamPlanner.keyZ(entry.getKey());
                if (Math.abs(x) >= edge || Math.abs(z) >= edge) continue;
                StreamColumns.Water own = entry.getValue();
                for (int[] side : SIDES) {
                    long next = StreamPlanner.key(x + side[0], z + side[1]);
                    check(water.containsKey(next) || banks.containsKey(next), "every neighbour is water or banked");
                    if (!freeze && !water.containsKey(next) && planned.containsKey(next)) interruptions++;
                }
                for (int y = own.level(); y <= own.top(); y++) {
                    Kind kind = cells.at(x, y, z);
                    if (!kind.water()) {
                        if (freeze && y == own.source() && kind == Kind.SOLID && !own.capped()) frozen++;
                        continue;
                    }
                    String where = name + " " + x + " " + y + " " + z + (freeze ? " frozen" : "");
                    check(stable(cells, x, y, z, kind), "fluid tick keeps the cell: " + where + " " + kind);
                    check(!spreads(cells, x, y, z, kind), "water does not spread: " + where + " " + kind);
                }
                if (!freeze) {
                    if (own.capped()) capped++;
                    else if (own.top() > own.source()) steps++;
                    if (own.source() > own.level()) raised++;
                    if (own.bottom() < own.level() - 1) filled++;
                }
            }
        }
        check(steps > 20 && capped > 5 && raised > 0 && filled > 3 && interruptions > 5 && frozen > 5
                        && (blockedColumns > 50 || chunks < 10) && shifted > 100,
                name + ": test covers steps, caps, raised sources, filled supports, interruptions, frozen sources"
                        + " and blocked columns: " + steps + " " + capped + " " + raised + " " + filled + " "
                        + interruptions + " " + frozen + " " + blockedColumns + " " + shifted);
        System.out.println("  " + name + ": " + water.size() + " water columns, " + steps + " steps, " + capped
                + " capped, " + raised + " raised sources, " + filled + " filled supports, " + interruptions
                + " interruptions, " + frozen + " frozen surfaces");
    }

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private enum Kind {
        SOURCE(8), FALLING(8), FLOWING_7(7), SOLID(0), AIR(0);

        final int amount;

        Kind(int amount) {
            this.amount = amount;
        }

        boolean water() {
            return amount > 0;
        }
    }

    /**
     * The blocks the feature writes, with the worst case elsewhere: air above every written column and bank,
     * solid ground below. With {@code freeze}, every surface source in a cold spot is ice.
     */
    private static final class Cells {
        final java.util.Map<Long, StreamColumns.Water> water;
        final java.util.Map<Long, java.util.SortedSet<Integer>> banks;
        final StreamColumns.Cold cold;
        boolean freeze;

        Cells(java.util.Map<Long, StreamColumns.Water> water, java.util.Map<Long, java.util.SortedSet<Integer>> banks,
                StreamColumns.Cold cold) {
            this.water = water;
            this.banks = banks;
            this.cold = cold;
        }

        Kind at(int x, int y, int z) {
            long key = StreamPlanner.key(x, z);
            StreamColumns.Water w = water.get(key);
            if (w != null) {
                if (y < w.level()) return Kind.SOLID;
                if (y <= w.source()) {
                    boolean surface = y == w.source() && w.top() == w.source();
                    return freeze && surface && cold.test(x, y, z) ? Kind.SOLID : Kind.SOURCE;
                }
                if (y <= w.top()) return w.capped() ? Kind.SOLID : y == w.top() ? Kind.FLOWING_7 : Kind.FALLING;
                return Kind.AIR;
            }
            java.util.SortedSet<Integer> bank = banks.get(key);
            if (bank != null) return y <= bank.last() ? Kind.SOLID : Kind.AIR;
            return Kind.SOLID;
        }
    }

    /** Vanilla FlowingFluid.getNewLiquid for a non-source cell gives the same state (sources never change). */
    private static boolean stable(Cells cells, int x, int y, int z, Kind kind) {
        if (kind == Kind.SOURCE) return true;
        Kind expected;
        if (cells.at(x, y + 1, z).water()) {
            expected = Kind.FALLING;
        } else {
            int sources = 0, max = 0;
            for (int[] side : SIDES) {
                Kind next = cells.at(x + side[0], y, z + side[1]);
                if (next == Kind.SOURCE) sources++;
                max = Math.max(max, next.amount);
            }
            Kind below = cells.at(x, y - 1, z);
            if (sources >= 2 && (below == Kind.SOLID || below == Kind.SOURCE)) expected = Kind.SOURCE;
            else expected = max - 1 == 7 ? Kind.FLOWING_7 : Kind.AIR;
        }
        return expected == kind;
    }

    /** Vanilla FlowingFluid.spread: water moves into air below, or sideways when it cannot fall. */
    private static boolean spreads(Cells cells, int x, int y, int z, Kind kind) {
        Kind below = cells.at(x, y - 1, z);
        if (below == Kind.AIR) return true;
        boolean hole = below.water();
        if (kind != Kind.SOURCE && hole) return false;
        for (int[] side : SIDES) {
            if (cells.at(x + side[0], y, z + side[1]) == Kind.AIR) return true;
        }
        return false;
    }

    /**
     * {@link GenerationCache} (the StreamCache store): bounded size, no global clear (recent and reused values
     * survive a rotation), and correct values under concurrent use.
     */
    private static void cache() {
        GenerationCache<Long, Long> cache = new GenerationCache<>(100);
        for (long i = 0; i < 10_000; i++) {
            cache.put(i, i * 3);
            check(cache.size() <= 200, "at most two generations held");
            // Entry 0 is read all the time and must stay.
            if (i > 0) check(Long.valueOf(0).equals(cache.get(0L)), "a value in use survives rotations");
        }
        check(cache.get(5_000L) == null, "old values are dropped");
        GenerationCache<Long, Long> plain = new GenerationCache<>(100);
        for (long i = 0; i < 1_000; i++) plain.put(i, i * 3);
        // The last put rotated: the newest full generation is still there (a rotation never empties the cache).
        for (long i = 900; i < 1_000; i++) check(Long.valueOf(i * 3).equals(plain.get(i)), "recent values survive a rotation");
        check(plain.get(899L) == null, "older generation dropped");

        GenerationCache<Long, Long> shared = new GenerationCache<>(64);
        java.util.concurrent.atomic.AtomicInteger wrong = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger over = new java.util.concurrent.atomic.AtomicInteger();
        List<Thread> threads = new java.util.ArrayList<>();
        for (int t = 0; t < 8; t++) {
            long seed = t;
            Thread thread = new Thread(() -> {
                java.util.Random random = new java.util.Random(seed);
                for (int i = 0; i < 200_000; i++) {
                    long key = random.nextInt(1_000);
                    Long value = shared.get(key);
                    if (value == null) shared.put(key, key * key);
                    else if (value != key * key) wrong.incrementAndGet();
                    // Racing puts may overfill a generation slightly before it rotates, never by much.
                    if (shared.size() > 2 * 64 + 16) over.incrementAndGet();
                }
            });
            threads.add(thread);
            thread.start();
        }
        for (Thread thread : threads) {
            try {
                thread.join();
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        }
        check(wrong.get() == 0, "concurrent values stay correct");
        check(over.get() == 0, "concurrent size stays bounded: " + over.get());
    }

    private static boolean rejected(Runnable create) {
        try {
            create.run();
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    private static java.util.Map<Long, Integer> window(java.util.Map<Long, Integer> planned, int x0, int z0, int x1, int z1) {
        java.util.Map<Long, Integer> part = new java.util.HashMap<>();
        planned.forEach((key, value) -> {
            int x = StreamPlanner.keyX(key), z = StreamPlanner.keyZ(key);
            if (x >= x0 && x <= x1 && z >= z0 && z <= z1) part.put(key, value);
        });
        return part;
    }

    private static boolean same(StreamPlanner.Params params, StreamPlanner.Terrain terrain, long a, long b) {
        for (int cx = -2; cx <= 2; cx++) {
            for (int cz = -2; cz <= 2; cz++) {
                StreamPlanner.Stream first = StreamPlanner.plan(a, cx, cz, params, terrain);
                StreamPlanner.Stream second = StreamPlanner.plan(b, cx, cz, params, terrain);
                if (first == null ? second != null : !first.equals(second)) return false;
            }
        }
        return true;
    }

    private static void verify(StreamPlanner.Stream stream, StreamPlanner.Params params, StreamPlanner.Terrain terrain) {
        streams++;
        List<StreamPlanner.Column> columns = stream.columns();
        check(stream.centre() >= params.minNodes() && stream.centre() <= columns.size(), "centre line length");
        StreamPlanner.Column spring = columns.get(0);
        check(spring.x() == stream.springX() && spring.z() == stream.springZ() && spring.water() == stream.springY(),
                "spring is the first column");
        check(stream.springY() + 1 >= params.minSpringY() && stream.springY() + 1 <= params.maxSpringY(),
                "spring height band");
        check(stream.springY() - stream.mouth().water() >= params.minDrop() - 1, "stream falls");
        Set<Long> keys = new HashSet<>();
        for (StreamPlanner.Column column : columns) {
            check(keys.add(StreamPlanner.key(column.x(), column.z())), "column listed once");
            check(Math.abs(column.x() - stream.springX()) <= params.reach()
                    && Math.abs(column.z() - stream.springZ()) <= params.reach(), "within planning reach");
            check(column.x() >= stream.minX() && column.x() <= stream.maxX() && column.z() >= stream.minZ()
                    && column.z() <= stream.maxZ(), "inside bounding box");
            // Water one below the ground, allowing one block for the bilinear lattice heights.
            check(column.water() <= terrain.surface(column.x(), column.z()), "water under the ground surface");
        }
        for (int i = 1; i < stream.centre(); i++) {
            StreamPlanner.Column previous = columns.get(i - 1), current = columns.get(i);
            check(Math.abs(previous.x() - current.x()) + Math.abs(previous.z() - current.z()) == 1,
                    "4-connected centre line");
            check(current.water() <= previous.water(), "water never flows uphill");
        }
    }

    private static void check(boolean value, String what) {
        if (!value) throw new AssertionError("Stream check failed: " + what);
        checks++;
    }
}
