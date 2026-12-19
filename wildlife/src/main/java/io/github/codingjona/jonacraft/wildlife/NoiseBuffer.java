package io.github.codingjona.jonacraft.wildlife;

import java.util.UUID;

/**
 * Bounded store of recent noises in one level. Fixed capacity, short lifetime, nearby noises of one kind merge
 * into one entry. Pure data structure; the adapter posts events and listeners ask for the loudest audible one.
 */
public final class NoiseBuffer {
    /**
     * EXTERNAL is reserved for sources outside this mod (for example a later voice-level bridge). FIGHT is a hostile
     * mob hitting something or being hit; only villagers listen to it (monsters ignore it, see {@link #MONSTER_MASK}).
     */
    public enum Source {
        PLAYER_SPRINT, BLOCK_BREAK, EXTERNAL, FIGHT;

        public int bit() { return 1 << ordinal(); }
    }

    /** Every source. */
    public static final int ALL = (1 << Source.values().length) - 1;
    /** What monsters react to: everything except fights (so a village fight does not pull in every zombie around). */
    public static final int MONSTER_MASK = ALL & ~Source.FIGHT.bit();

    /** {@code range} is the distance in blocks at which the noise fades to nothing. */
    public record Noise(double x, double y, double z, float range, Source source, UUID sourceId, long time) {
        public Noise {
            range = range != range ? 0f : Math.max(0f, Math.min(MAX_RANGE, range));
            if (source == null) source = Source.EXTERNAL;
        }

        /** Loudness heard at a point: 1 at the origin, 0 at or beyond the range. */
        public float loudnessAt(double px, double py, double pz) {
            if (range <= 0f) return 0f;
            double dx = x - px, dy = y - py, dz = z - pz;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            return d >= range ? 0f : (float) (1.0 - d / range);
        }
    }

    public static final int CAPACITY = 32;
    /**
     * At most this many slots hold fight noises, and a fight noise only ever replaces another fight noise or a free
     * slot: a mob farm or a big fight can never push out the block-break and sprint noises monsters rely on.
     */
    public static final int FIGHT_CAPACITY = 6;
    public static final int LIFETIME_TICKS = 200;
    public static final double MERGE_DISTANCE = 3.0;
    public static final float MAX_RANGE = 48f;

    private final Noise[] slots = new Noise[CAPACITY];
    private long posted;
    private long merged;

    /** Adds a noise; one of the same kind within the merge distance is refreshed instead (louder range wins). */
    public void post(Noise noise) {
        if (noise == null || noise.range() <= 0f || noise.x() != noise.x() || noise.y() != noise.y()
                || noise.z() != noise.z()) {
            return;
        }
        posted++;
        int free = -1, oldest = 0, oldestFight = -1, fights = 0;
        boolean fight = noise.source() == Source.FIGHT;
        for (int i = 0; i < CAPACITY; i++) {
            Noise n = slots[i];
            if (n == null || expired(n, noise.time())) {
                slots[i] = null;
                if (free < 0) free = i;
                continue;
            }
            double dx = n.x() - noise.x(), dy = n.y() - noise.y(), dz = n.z() - noise.z();
            if (n.source() == noise.source() && dx * dx + dy * dy + dz * dz <= MERGE_DISTANCE * MERGE_DISTANCE) {
                slots[i] = new Noise(noise.x(), noise.y(), noise.z(), Math.max(n.range(), noise.range()),
                        noise.source(), noise.sourceId(), noise.time());
                merged++;
                return;
            }
            if (slots[oldest] == null || n.time() < slots[oldest].time()) oldest = i;
            if (n.source() == Source.FIGHT) {
                fights++;
                if (oldestFight < 0 || n.time() < slots[oldestFight].time()) oldestFight = i;
            }
        }
        if (fight) {
            if (fights >= FIGHT_CAPACITY || (free < 0 && oldestFight >= 0)) slots[oldestFight] = noise;
            else if (free >= 0) slots[free] = noise;
            // else: the buffer is full of other noises; the fight noise is dropped, nothing is evicted.
            return;
        }
        slots[free >= 0 ? free : oldest] = noise;
    }

    /** The loudest unexpired noise audible at a point, or null. At most CAPACITY comparisons. */
    public Noise loudestAt(double x, double y, double z, long now) {
        return loudestAt(x, y, z, now, Long.MIN_VALUE);
    }

    /** Like {@link #loudestAt(double, double, double, long)}, but only noises posted or refreshed after a time. */
    public Noise loudestAt(double x, double y, double z, long now, long newerThan) {
        return loudestAt(x, y, z, now, newerThan, ALL);
    }

    /** Like {@link #loudestAt(double, double, double, long, long)}, restricted to the sources in {@code mask}. */
    public Noise loudestAt(double x, double y, double z, long now, long newerThan, int mask) {
        Noise best = null;
        float bestLoudness = 0f;
        for (Noise n : slots) {
            if (n == null || expired(n, now) || n.time() <= newerThan || (mask & n.source().bit()) == 0) continue;
            float loudness = n.loudnessAt(x, y, z);
            if (loudness > bestLoudness) {
                best = n;
                bestLoudness = loudness;
            }
        }
        return best;
    }

    /** Unexpired noises, newest first. At most CAPACITY entries; for diagnostics. */
    public java.util.List<Noise> snapshot(long now) {
        java.util.List<Noise> list = new java.util.ArrayList<>();
        for (Noise n : slots) if (n != null && !expired(n, now)) list.add(n);
        list.sort((a, b) -> Long.compare(b.time(), a.time()));
        return list;
    }

    public int size(long now) {
        int count = 0;
        for (Noise n : slots) if (n != null && !expired(n, now)) count++;
        return count;
    }

    public void clear() { java.util.Arrays.fill(slots, null); }
    public long posted() { return posted; }
    public long merged() { return merged; }

    // A clock that moved backwards (time set) also expires the entry.
    private static boolean expired(Noise n, long now) {
        return now < n.time() || now - n.time() > LIFETIME_TICKS;
    }
}
