package io.github.codingjona.jonacraft.wildlife;

import java.util.UUID;

/** Pure arithmetic used by entity adapters; kept free of Minecraft types so it can be tested without a game. */
public final class AdapterMath {
    public static final int DECISION_INTERVAL_TICKS = 10;
    public static final float TRAIT_MIN = 0.15f;
    public static final float TRAIT_MAX = 0.85f;
    public static final float INITIAL_NEED_MIN = 0.15f;
    public static final float INITIAL_NEED_MAX = 0.55f;

    private AdapterMath() {}

    /** Stable personality for an individual: same UUID, same traits; every trait within TRAIT_MIN..TRAIT_MAX. */
    public static Personality personalityFor(UUID id) {
        long seed = seed(id);
        return new Personality(range(seed, 1, TRAIT_MIN, TRAIT_MAX), range(seed, 2, TRAIT_MIN, TRAIT_MAX),
                range(seed, 3, TRAIT_MIN, TRAIT_MAX), range(seed, 4, TRAIT_MIN, TRAIT_MAX));
    }

    /** Starting needs for an individual without persisted state: moderate, deterministic, never frightened. */
    public static Needs initialNeeds(UUID id) {
        long seed = seed(id);
        return new Needs(range(seed, 5, INITIAL_NEED_MIN, INITIAL_NEED_MAX),
                range(seed, 6, INITIAL_NEED_MIN, INITIAL_NEED_MAX),
                range(seed, 7, INITIAL_NEED_MIN, INITIAL_NEED_MAX), 0f);
    }

    /** Linear threat: 1 at contact, 0 at or beyond the radius, 0 for sneaking observers or invalid input. */
    public static float threatFromDistance(double distance, double radius, boolean sneaking) {
        if (sneaking || !(radius > 0) || distance != distance || distance >= radius) return 0f;
        return Needs.unit((float) (1.0 - Math.max(0.0, distance) / radius));
    }

    /** First decision tick; spreads individuals over the interval by entity id. */
    public static long firstDecisionTick(long now, int entityId, int interval) {
        return now + Math.floorMod(entityId, Math.max(1, interval));
    }

    /** Due when the scheduled tick is reached, or when it lies implausibly far ahead (game time moved back). */
    public static boolean decisionDue(long now, long next, int interval) {
        return now >= next || next - now > Math.max(1, interval);
    }

    /** Non-negative elapsed ticks; a clock that moved backwards counts as no time. */
    public static long elapsedTicks(long now, long last) {
        return now > last ? now - last : 0L;
    }

    /** True when the offset to a target is inside a horizontal circle and a vertical band. */
    public static boolean withinReach(double dx, double dy, double dz, double horizontal, double vertical) {
        return dx * dx + dz * dz <= horizontal * horizontal && Math.abs(dy) <= vertical;
    }

    /** Deterministic horizontal sample offset in -radius..radius for bounded block searches. */
    public static int sampleOffset(long seed, long round, int index, int radius) {
        int r = Math.max(0, radius);
        long mixed = mix(seed ^ mix(round * 0x9E3779B97F4A7C15L + index));
        return (int) Math.floorMod(mixed, (long) (2 * r + 1)) - r;
    }

    /**
     * Whether a running goal keeps an added goal from starting. As in vanilla, a running goal that shares a flag
     * blocks when it has a better (lower) priority or the same priority; the one exception is a vanilla idle
     * stroll at the same priority, which yields. Goals added "at the priority of the random stroll" are meant to
     * replace that idle walk; without the exception they are never even asked while the stroll runs.
     */
    public static boolean goalBlocks(int ownPriority, int runningPriority, boolean sharesFlag, boolean runningIsIdleStroll) {
        if (!sharesFlag) return false;
        if (runningPriority < ownPriority) return true;
        return runningPriority == ownPriority && !runningIsIdleStroll;
    }

    public static long seed(UUID id) {
        return id == null ? 0L : mix(id.getMostSignificantBits() ^ Long.rotateLeft(id.getLeastSignificantBits(), 32));
    }

    private static float range(long seed, int stream, float min, float max) {
        float unit = (mix(seed + stream * 0x9E3779B97F4A7C15L) >>> 40) / (float) (1 << 24);
        return Math.max(min, Math.min(max, min + unit * (max - min)));
    }

    // SplitMix64 finalizer.
    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
