package io.github.codingjona.jonacraft.building.logic;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.ToDoubleBiFunction;

/**
 * Bounded, thread-safe cache of a value per (object, support) key pair. Used with interned block states (identity
 * equality), so a hit is two hash lookups and no allocation. Bounded by clearing everything when {@link #limit}
 * entries are reached (the working set — distinct object × support state pairs actually in a world — is small).
 *
 * @param <K> key type; must have identity-like {@code equals}/{@code hashCode} (block states do)
 */
public final class SeatCache<K> {
    private final Map<K, Map<K, Double>> table = new ConcurrentHashMap<>();
    private final AtomicInteger size = new AtomicInteger();
    private final AtomicLong computations = new AtomicLong();
    private final int limit;

    public SeatCache(int limit) {
        this.limit = limit;
    }

    /**
     * Only supports whose outline cannot depend on the position may be cached: no block entity (shulker boxes, moving
     * pistons and modded blocks read it in {@code getShape}) and no offset function (plants move their shape by a
     * position hash).
     */
    public static boolean cacheable(boolean supportHasBlockEntity, boolean supportHasOffsetFunction) {
        return !supportHasBlockEntity && !supportHasOffsetFunction;
    }

    /** Cached value or {@code NaN} on a miss. Allocation free. */
    public double lookup(K object, K support) {
        Map<K, Double> row = table.get(object);
        if (row != null) {
            Double hit = row.get(support);
            if (hit != null) {
                return hit;
            }
        }
        return Double.NaN;
    }

    /** Cached value for the pair, computing (and counting) it on a miss. */
    public double get(K object, K support, ToDoubleBiFunction<K, K> compute) {
        double cached = lookup(object, support);
        if (!Double.isNaN(cached)) {
            return cached;
        }
        return store(object, support, compute.applyAsDouble(object, support));
    }

    /** Stores a freshly computed value (counted as one computation) and returns it. */
    public double store(K object, K support, double value) {
        computations.incrementAndGet();
        if (size.incrementAndGet() > limit) {
            clear();
            size.incrementAndGet();
        }
        table.computeIfAbsent(object, k -> new ConcurrentHashMap<>()).put(support, value);
        return value;
    }

    /** Drops everything (config change, tag / data pack reload). */
    public void clear() {
        table.clear();
        size.set(0);
    }

    /** Number of misses since creation — test hook. */
    public long computations() {
        return computations.get();
    }

    public int size() {
        return size.get();
    }
}
