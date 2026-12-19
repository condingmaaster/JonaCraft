package io.github.codingjona.jonacraft.terra;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * What one chunk writes for the planned streams, decided only from planned water levels, a blocked predicate
 * and a cold predicate, never from blocks already in the world. All inputs are pure functions of the seed, so
 * two chunks sharing a border make the same decision about every column near it, whatever order they generate
 * in, and the written water is stable under vanilla fluid ticks (checked cell by cell in StreamSelfTest):
 * <ul>
 *   <li>a column carries water exactly when it is planned and not blocked ("active");</li>
 *   <li>its sources reach from the planned level up to {@code source}: one higher where vanilla would turn the
 *       cell above into a source anyway (two source neighbours beside it, a source below);</li>
 *   <li>above that, falling water reaches up to the highest active neighbour's top source with a flowing cell
 *       at the top, so that cell always has a source beside it; where a higher neighbour lies in a cold spot
 *       (its surface source may freeze to ice), the column is capped with solid blocks instead, so nothing
 *       relies on a source that can freeze;</li>
 *   <li>below the planned level the column is solid down to the lowest active neighbour level, so a lower
 *       neighbour's source never runs into a cave under it;</li>
 *   <li>every other column next to an active one gets banks at that neighbour's source heights, so a stream
 *       that is interrupted (blocked column) ends against ground instead of spilling.</li>
 * </ul>
 */
public final class StreamColumns {
    private StreamColumns() {}

    /**
     * Planned columns the caller passes around its rectangle on every side. Source raises spread from column to
     * column, so the window must be wider than the longest chain of raises (the self-test compares windows).
     */
    public static final int MARGIN = 8;

    /** True where no water may be written, given the column's planned water level. */
    @FunctionalInterface
    public interface Blocked {
        boolean test(int x, int z, int water);
    }

    /** True where a water source at this height may freeze (a biome cold enough to snow there). */
    @FunctionalInterface
    public interface Cold {
        boolean test(int x, int y, int z);
    }

    /**
     * One water column: solid from {@code bottom} up to {@code level - 1}, sources from {@code level} to
     * {@code source}, then up to {@code top} either falling water with a flowing cell at the top or, when
     * {@code capped}, solid blocks.
     */
    public record Water(int bottom, int level, int source, int top, boolean capped) {
        public Water {
            if (bottom > level || source < level || top < source) {
                throw new IllegalArgumentException("Inconsistent water column");
            }
        }

        public boolean isSource(int y) {
            return y >= level && y <= source;
        }
    }

    /** Writes for the own columns: water columns, and bank heights for dry columns beside active ones. */
    public record Plan(Map<Long, Water> water, Map<Long, SortedSet<Integer>> banks) {}

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int MAX_ROUNDS = 256;

    private record Cell(long column, int y) {}

    /**
     * @param planned planned water level of every column in the rectangle widened by {@link #MARGIN} blocks on
     *                every side (lowest level where streams overlap)
     * @param blocked columns that must stay untouched (structures); asked only about the rectangle and its
     *                one-block border
     * @param cold    heights where a surface source may freeze
     */
    public static Plan plan(Map<Long, Integer> planned, Blocked blocked, Cold cold, int x0, int z0, int x1, int z1) {
        // Active (planned, not blocked) columns, needed for the rectangle and its one-block border only.
        Map<Long, Integer> active = new HashMap<>();
        for (Map.Entry<Long, Integer> entry : planned.entrySet()) {
            long key = entry.getKey();
            int x = StreamPlanner.keyX(key), z = StreamPlanner.keyZ(key);
            if (x < x0 - 1 || x > x1 + 1 || z < z0 - 1 || z > z1 + 1) continue;
            if (!blocked.test(x, z, entry.getValue())) active.put(key, entry.getValue());
        }

        // Top source per column and capped columns, as a fixed point computed from the previous round only
        // (so the result does not depend on map order). Top sources only rise, so this ends. It runs over all
        // planned columns, blocked ones included: that only adds raises and caps, which are safe (a raised
        // source has water or banks beside it at every height, a cap holds what is beside it), and it keeps
        // the structure lookup to the columns beside the chunk.
        Map<Long, Integer> source = new HashMap<>(planned);
        Set<Long> capped = new HashSet<>();
        Map<Cell, Boolean> coldCache = new HashMap<>();
        for (int round = 0; round < MAX_ROUNDS; round++) {
            Map<Long, Integer> nextSource = new HashMap<>(source);
            Set<Long> nextCapped = new HashSet<>();
            for (Map.Entry<Long, Integer> entry : planned.entrySet()) {
                long key = entry.getKey();
                int x = StreamPlanner.keyX(key), z = StreamPlanner.keyZ(key);
                int own = source.get(key);
                boolean higher = false, cap = false;
                int sourcesAbove = 0;
                for (int[] side : SIDES) {
                    long next = StreamPlanner.key(x + side[0], z + side[1]);
                    Integer nextLevel = planned.get(next);
                    if (nextLevel == null) continue;
                    int nextTop = source.get(next);
                    if (nextTop > own) {
                        higher = true;
                        int y = nextTop;
                        int nx = x + side[0], nz = z + side[1];
                        if (coldCache.computeIfAbsent(new Cell(next, y), k -> cold.test(nx, y, nz))) {
                            cap = true;
                        }
                    }
                    if (nextLevel <= own + 1 && own + 1 <= nextTop) sourcesAbove++;
                }
                if (cap) {
                    nextCapped.add(key);
                } else if (higher && sourcesAbove >= 2) {
                    nextSource.put(key, own + 1);
                }
            }
            boolean stable = nextSource.equals(source) && nextCapped.equals(capped);
            source = nextSource;
            capped = nextCapped;
            if (stable) break;
        }

        Map<Long, Water> water = new LinkedHashMap<>();
        Map<Long, SortedSet<Integer>> banks = new LinkedHashMap<>();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                long key = StreamPlanner.key(x, z);
                Integer own = active.get(key);
                if (own != null) {
                    int ownSource = source.get(key);
                    int top = ownSource, bottom = own;
                    for (int[] side : SIDES) {
                        long next = StreamPlanner.key(x + side[0], z + side[1]);
                        Integer nextLevel = active.get(next);
                        if (nextLevel == null) continue;
                        top = Math.max(top, source.get(next));
                        bottom = Math.min(bottom, nextLevel);
                    }
                    water.put(key, new Water(bottom, own, ownSource, top, capped.contains(key) && top > ownSource));
                } else {
                    TreeSet<Integer> heights = new TreeSet<>();
                    for (int[] side : SIDES) {
                        long next = StreamPlanner.key(x + side[0], z + side[1]);
                        Integer nextLevel = active.get(next);
                        if (nextLevel == null) continue;
                        for (int y = nextLevel; y <= source.get(next); y++) heights.add(y);
                    }
                    if (!heights.isEmpty()) banks.put(key, Collections.unmodifiableSortedSet(heights));
                }
            }
        }
        return new Plan(water, banks);
    }
}
