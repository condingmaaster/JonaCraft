package io.github.codingjona.jonacraft.terra;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * What one chunk writes for the planned streams, decided only from planned water levels and a blocked
 * predicate, never from blocks already in the world. Both inputs are pure functions of the seed, so two
 * chunks sharing a border make the same decision about every column near it, whatever order they generate
 * in, and every written column is self-sufficient:
 * <ul>
 *   <li>a column carries water exactly when it is planned and not blocked ("active");</li>
 *   <li>its step water reaches up to the highest <em>active</em> neighbour, so the flowing cell at the top
 *       always has a source beside it;</li>
 *   <li>every other column next to an active one gets a bank at that neighbour's water level, so a stream
 *       that is interrupted (blocked column) ends against ground instead of spilling.</li>
 * </ul>
 */
public final class StreamColumns {
    private StreamColumns() {}

    /** True where no water may be written, given the column's planned water level. */
    @FunctionalInterface
    public interface Blocked {
        boolean test(int x, int z, int water);
    }

    /** Water surface (a source) at {@code level}, falling water above it and a flowing cell at {@code top}. */
    public record Water(int level, int top) {
        public Water {
            if (top < level) throw new IllegalArgumentException("Step top below the water level");
        }
    }

    /** Writes for the own columns: water columns, and bank levels for dry columns beside active ones. */
    public record Plan(Map<Long, Water> water, Map<Long, SortedSet<Integer>> banks) {}

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /**
     * @param planned planned water level of every column in the rectangle widened by one block on every side
     *                (lowest level where streams overlap)
     * @param blocked columns that must stay untouched (structures)
     */
    public static Plan plan(Map<Long, Integer> planned, Blocked blocked, int x0, int z0, int x1, int z1) {
        Map<Long, Integer> active = new LinkedHashMap<>();
        for (Map.Entry<Long, Integer> entry : planned.entrySet()) {
            long key = entry.getKey();
            if (!blocked.test(StreamPlanner.keyX(key), StreamPlanner.keyZ(key), entry.getValue())) {
                active.put(key, entry.getValue());
            }
        }
        Map<Long, Water> water = new LinkedHashMap<>();
        Map<Long, SortedSet<Integer>> banks = new LinkedHashMap<>();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                long key = StreamPlanner.key(x, z);
                Integer own = active.get(key);
                if (own != null) {
                    int top = own;
                    for (int[] side : SIDES) {
                        Integer next = active.get(StreamPlanner.key(x + side[0], z + side[1]));
                        if (next != null && next > top) top = next;
                    }
                    water.put(key, new Water(own, top));
                } else {
                    TreeSet<Integer> levels = new TreeSet<>();
                    for (int[] side : SIDES) {
                        Integer next = active.get(StreamPlanner.key(x + side[0], z + side[1]));
                        if (next != null) levels.add(next);
                    }
                    if (!levels.isEmpty()) banks.put(key, Collections.unmodifiableSortedSet(levels));
                }
            }
        }
        return new Plan(water, banks);
    }
}
