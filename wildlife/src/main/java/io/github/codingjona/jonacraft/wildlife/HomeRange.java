package io.github.codingjona.jonacraft.wildlife;

/**
 * Home range anchor of an animal (a herd shares one anchor in practice: members adopt it from each other). Daily
 * movement stays within a radius around it; fleeing may leave it, and the animal drifts back afterwards. Only a
 * coordinate: nothing here tracks or loads chunks, and the walk back is made in short legs from wherever the animal
 * is. Pure; the adapter saves the three ints.
 */
public record HomeRange(int x, int y, int z) {
    /** Horizontal world limit (vanilla world border maximum). */
    public static final int WORLD_LIMIT = 29_999_984;
    /** An anchor further away than this (teleported, moved by a player, edited) is dropped and set anew. */
    public static final double STALE_DISTANCE = 512.0;
    public static final double DEER_RADIUS = 40.0;
    public static final double WOLF_RADIUS = 64.0;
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

    /** Stuck-leg count after a new leg starts at {@code distance}; {@code previous} is NaN before the first leg. */
    public static int stuckLegs(int stuck, double previous, double distance) {
        if (!(previous == previous) || distance <= previous - LEG_PROGRESS) return 0;
        return stuck + 1;
    }

    public static boolean validXZ(int x, int z) {
        // Not Math.abs: it stays negative for Integer.MIN_VALUE.
        return x >= -WORLD_LIMIT && x <= WORLD_LIMIT && z >= -WORLD_LIMIT && z <= WORLD_LIMIT;
    }

    /** Sanitised anchor from saved data, or null when the values cannot be a valid position. */
    public static HomeRange decode(int[] data, int minY, int maxY) {
        if (data == null || data.length != 3) return null;
        if (!validXZ(data[0], data[2]) || data[1] < minY || data[1] > maxY) return null;
        return new HomeRange(data[0], data[1], data[2]);
    }

    public int[] encode() { return new int[] {x, y, z}; }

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
