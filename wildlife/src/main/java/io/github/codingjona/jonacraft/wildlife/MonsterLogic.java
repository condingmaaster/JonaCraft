package io.github.codingjona.jonacraft.wildlife;

/**
 * Pure positioning arithmetic for the monster adapters: group approach slots, loss of interest, and the
 * distance band of a ranged attacker. Changes where monsters go, never how hard they hit.
 */
public final class MonsterLogic {
    public enum BandMove { ADVANCE, HOLD, RETREAT }

    /** Ticks a pursuer keeps going without seeing its target before it gives up. */
    public static final int INTEREST_TICKS = 160;
    public static final int MAX_SLOTS = 6;
    /** Beyond this distance pursuers walk straight at the target; the spread only shapes the last metres. */
    public static final double SPREAD_START = 9.0;
    public static final double SPREAD_RADIUS = 2.2;
    public static final double BAND_NEAR = 7.0;
    public static final double BAND_FAR = 12.0;
    public static final double BAND_MARGIN = 1.0;

    private MonsterLogic() {}

    /**
     * Approach angle offset in degrees for a pursuer that is number {@code rank} of {@code count} around one
     * target: slots fan out symmetrically (0, +60, -60, +120, -120, 180) so a group closes in from several
     * sides instead of queueing. Deterministic; a lone pursuer gets 0.
     */
    public static float spreadAngle(int rank, int count) {
        int n = Math.max(1, Math.min(MAX_SLOTS, count));
        int r = Math.floorMod(rank, n);
        if (n == 1 || r == 0) return 0f;
        float step = 360f / Math.max(n, 3);
        int ring = (r + 1) / 2;
        float angle = Math.min(180f, ring * step);
        return (r % 2 == 1) ? angle : -angle;
    }

    /**
     * Point {x, z} to walk to: the target itself when far or alone, otherwise a spot on a small circle around
     * the target, rotated from the pursuer's own bearing by its slot angle. The offset fades in with proximity.
     */
    public static double[] approachPoint(double px, double pz, double tx, double tz, float slotDegrees) {
        double dx = px - tx, dz = pz - tz;
        double d = Math.sqrt(dx * dx + dz * dz);
        if (slotDegrees == 0f || d >= SPREAD_START || d < 1.0e-6) return new double[] {tx, tz};
        double fade = Math.min(1.0, (SPREAD_START - d) / (SPREAD_START - SPREAD_RADIUS));
        double a = Math.toRadians(slotDegrees) * fade;
        double cos = Math.cos(a), sin = Math.sin(a);
        double ux = (dx * cos - dz * sin) / d, uz = (dx * sin + dz * cos) / d;
        // Inside the circle the pursuer simply closes in: the slot must never push it away from the target.
        double radius = Math.min(SPREAD_RADIUS, d * 0.8);
        return new double[] {tx + ux * radius, tz + uz * radius};
    }

    /** True once the target has been out of sight for longer than the interest span. */
    public static boolean lostInterest(long now, long lastSeen) {
        return now < lastSeen || now - lastSeen > INTEREST_TICKS;
    }

    /**
     * Distance-band decision with a dead zone: retreat inside the near edge, advance beyond the far edge, and
     * keep the previous movement inside the margins so the archer does not dither at a border.
     */
    public static BandMove band(BandMove previous, double distance, double near, double far) {
        if (distance != distance) return BandMove.HOLD;
        if (distance < near) return BandMove.RETREAT;
        if (distance > far) return BandMove.ADVANCE;
        if (previous == BandMove.RETREAT && distance < near + BAND_MARGIN) return BandMove.RETREAT;
        if (previous == BandMove.ADVANCE && distance > far - BAND_MARGIN) return BandMove.ADVANCE;
        return BandMove.HOLD;
    }

    /** Strafe direction (+1 or -1) for an individual, flipping every few seconds on its own schedule. */
    public static int strafeSide(long seed, long gameTime) {
        long period = 60 + Math.floorMod(seed, 40L);
        return Math.floorMod(Math.floorDiv(gameTime + Math.floorMod(seed >>> 8, period), period) + seed, 2L) == 0 ? 1 : -1;
    }
}
