package io.github.codingjona.jonacraft.wildlife;

/**
 * Home range anchor of an animal (a herd shares one anchor in practice: members adopt it from each other). Daily
 * movement stays within a radius around it; fleeing may leave it, and the animal drifts back afterwards. Only a
 * coordinate: nothing here tracks or loads chunks, and the walk back is made in short legs from wherever the animal
 * is. Pure; the adapter saves the ints.
 *
 * <p>{@code stamp} is the game time at which the anchor was set. When an anchor moves (a stuck animal makes its own
 * position the new home), herd members that see a newer anchor nearby adopt it, so a herd keeps one range. Anchors
 * from older saves carry stamp 0 and never win against a stamped one.
 */
public record HomeRange(int x, int y, int z, long stamp) {
    /** Horizontal world limit (vanilla world border maximum). */
    public static final int WORLD_LIMIT = 29_999_984;
    /** An anchor further away than this (teleported, moved by a player, edited) is dropped and set anew. */
    public static final double STALE_DISTANCE = 512.0;
    public static final double DEER_RADIUS = 40.0;
    public static final double WOLF_RADIUS = 64.0;
    /** Farm animals have no pen detection: a soft point where they were first seen, and a small radius around it. */
    public static final double FARM_RADIUS = 24.0;
    /** Water may lie this much outside the radius (a stream along the edge of the range). */
    public static final double WATER_MARGIN = 16.0;
    /** The walk back ends inside this share of the radius (hysteresis against hovering at the edge). */
    public static final double RETURN_INSIDE = 0.6;
    /** Idle shifts head home instead of anywhere once beyond this share of the radius. */
    public static final double SHIFT_HOME_SHARE = 0.7;
    public static final double RETURN_LEG = 12.0;
    /** A leg counts as progress when it brought the animal at least this much closer. */
    public static final double LEG_PROGRESS = 2.0;
    /** After this many legs without progress (river, cliff, fence in the way) the anchor moves to the animal. */
    public static final int MAX_STUCK_LEGS = 6;

    public HomeRange(int x, int y, int z) {
        this(x, y, z, 0L);
    }

    public HomeRange {
        stamp = Math.max(0L, stamp);
    }

    /** Stuck-leg count after a new leg starts at {@code distance}; {@code previous} is NaN before the first leg. */
    public static int stuckLegs(int stuck, double previous, double distance) {
        if (!(previous == previous) || distance <= previous - LEG_PROGRESS) return 0;
        return stuck + 1;
    }

    /**
     * Counts walk-back legs that really started. A refused path (budget), an unloaded target or a failed
     * {@code moveTo} starts no leg and so never counts: before, such idle ticks advanced the count and six refusals
     * in a row moved the anchor although nothing had been tried against an obstacle.
     */
    public static final class LegCounter {
        private int stuck;
        private double last = Double.NaN;

        /** The count a leg started now at {@code distance} would give; nothing is committed. */
        public int peek(double distance) { return stuckLegs(stuck, last, distance); }

        /** True when a leg started now would be the {@link #MAX_STUCK_LEGS}th without progress. */
        public boolean exhausted(double distance) { return peek(distance) >= MAX_STUCK_LEGS; }

        /** A leg has really started at {@code distance}. */
        public void started(double distance) {
            stuck = peek(distance);
            last = distance;
        }

        public void reset() {
            stuck = 0;
            last = Double.NaN;
        }

        public int stuck() { return stuck; }
    }

    public static boolean validXZ(int x, int z) {
        // Not Math.abs: it stays negative for Integer.MIN_VALUE.
        return x >= -WORLD_LIMIT && x <= WORLD_LIMIT && z >= -WORLD_LIMIT && z <= WORLD_LIMIT;
    }

    /**
     * Saved anchor data counts for the dimension the animal is in now. A save without a dimension key (written
     * before the key existed) counts as the current dimension.
     */
    public static boolean sameDimension(String saved, String current) {
        return saved == null || saved.isEmpty() || saved.equals(current);
    }

    /** Sanitised anchor from saved data (x, y, z or x, y, z, stamp high, stamp low), or null when invalid. */
    public static HomeRange decode(int[] data, int minY, int maxY) {
        if (data == null || (data.length != 3 && data.length != 5)) return null;
        if (!validXZ(data[0], data[2]) || data[1] < minY || data[1] > maxY) return null;
        long stamp = data.length == 5 ? ((long) data[3] << 32) | (data[4] & 0xFFFFFFFFL) : 0L;
        return new HomeRange(data[0], data[1], data[2], stamp);
    }

    public int[] encode() { return new int[] {x, y, z, (int) (stamp >>> 32), (int) stamp}; }

    /** Whether this anchor was set after {@code other} (a missing anchor is older than any). */
    public boolean newerThan(HomeRange other) { return other == null || stamp > other.stamp; }

    /** Horizontal distance from a position to the anchor (block centre). */
    public double distanceTo(double px, double pz) {
        return Math.hypot(px - (x + 0.5), pz - (z + 0.5));
    }

    /** An anchor implausibly far from the animal (or none) means: set a new one where the animal is now. */
    public static boolean stale(HomeRange home, double px, double pz) {
        return home == null || !(home.distanceTo(px, pz) <= STALE_DISTANCE);
    }

    /**
     * Walking-back state with hysteresis: starts beyond the radius, continues until well inside
     * ({@link #RETURN_INSIDE} of the radius).
     */
    public static boolean returning(boolean wasReturning, double distance, double radius) {
        if (!(distance == distance) || !(radius > 0)) return false;
        return wasReturning ? distance > radius * RETURN_INSIDE : distance > radius;
    }

    /** Whether an idle shift should head home rather than in a random direction. */
    public static boolean shiftHome(double distance, double radius) {
        return radius > 0 && distance > radius * SHIFT_HOME_SHARE;
    }

    /** Next leg towards the anchor: at most {@code leg} blocks, ending at the anchor when it is closer. */
    public double[] legToward(double px, double pz, double leg) {
        double dx = x + 0.5 - px, dz = z + 0.5 - pz;
        double d = Math.hypot(dx, dz);
        if (!(d > 1e-6)) return new double[] {px, pz};
        double step = Math.min(d, Math.max(0.0, leg));
        return new double[] {px + dx / d * step, pz + dz / d * step};
    }
}
