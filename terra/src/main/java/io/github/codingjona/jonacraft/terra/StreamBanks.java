package io.github.codingjona.jonacraft.terra;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;

/**
 * Decoration of stream banks ("Bachufer"): which dry bank columns of a {@link StreamColumns.Plan} get river
 * pebbles, sedge or a moss carpet. A pure function of the plan and the position, so the chunks on both sides of a
 * border decide every column the same way; no block of the world is read here.
 *
 * <p>Only bank columns qualify, never a planned stream column (active or kept dry by a structure), and the
 * decoration always sits above the highest bank level ({@code banks.last()}): in the fluid model of the stream
 * self-test that cell is air no water reaches, so the plants are never washed away and never stand in water. The
 * world side ({@code MountainStreamFeature}) places a decoration only where the ground ends right at the bank
 * level (or one block above it) under open air.
 */
public final class StreamBanks {
    /** What lies on a bank column. */
    public enum Kind { PEBBLES, SEDGE, MOSS }

    /** One decoration; {@code count} is the number of pebbles (1 to 3), 1 for the plants. */
    public record Decoration(Kind kind, int count) {}

    /** Shares out of 100 bank columns: pebbles, sedge, moss; the rest stays bare. */
    public static final int PEBBLE_SHARE = 16;
    public static final int SEDGE_SHARE = 14;
    public static final int MOSS_SHARE = 8;

    private StreamBanks() {}

    /**
     * Decorations of the plan's bank columns.
     *
     * @param plan    the plan of one chunk
     * @param planned every planned stream column the plan was made from (keys of {@link StreamPlanner#key})
     */
    public static Map<Long, Decoration> decorate(StreamColumns.Plan plan, Set<Long> planned) {
        Map<Long, Decoration> out = new LinkedHashMap<>();
        for (Map.Entry<Long, SortedSet<Integer>> entry : plan.banks().entrySet()) {
            long key = entry.getKey();
            if (planned.contains(key) || plan.water().containsKey(key) || entry.getValue().isEmpty()) continue;
            Decoration decoration = decide(StreamPlanner.keyX(key), StreamPlanner.keyZ(key));
            if (decoration != null) out.put(key, decoration);
        }
        return out;
    }

    /** The decoration a bank column at (x, z) gets, or null for a bare bank. */
    public static Decoration decide(int x, int z) {
        int h = hash(x, z);
        int roll = h % 100;
        if (roll < PEBBLE_SHARE) {
            int size = (h >>> 8) % 10;
            return new Decoration(Kind.PEBBLES, size < 5 ? 1 : size < 8 ? 2 : 3);
        }
        if (roll < PEBBLE_SHARE + SEDGE_SHARE) return new Decoration(Kind.SEDGE, 1);
        if (roll < PEBBLE_SHARE + SEDGE_SHARE + MOSS_SHARE) return new Decoration(Kind.MOSS, 1);
        return null;
    }

    /** Position hash, different from the one choosing the stream beds. */
    static int hash(int x, int z) {
        int h = x * 0x2C1B3C6D ^ z * 0x297A2D39 ^ 0x5BD1E995;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 13;
        h *= 0x297A2D39;
        h ^= h >>> 16;
        return h & 0x7FFFFFFF;
    }
}
