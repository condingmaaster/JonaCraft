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

    // ---- Hearing -------------------------------------------------------------------------------------------

    /** Loudness (0..1) below which a monster ignores a noise. */
    public static final float HEARING_MIN_LOUDNESS = 0.15f;
    /** Blocks of hearing range lost per solid block between the noise and the listener. */
    public static final float WALL_ATTENUATION = 1.0f;
    /** More solid blocks than this muffle no further (and end the ray sampling early). */
    public static final int MAX_WALL_BLOCKS = 6;
    public static final int MAX_RAY_SAMPLES = 24;
    /** Ticks a monster stays interested after the last noise it heard. */
    public static final int HEARING_INTEREST_TICKS = 200;
    public static final int TURN_TICKS = 15;
    public static final int SEARCH_TICKS = 120;
    public static final double ARRIVE_DISTANCE = 2.0;
    public static final double RETARGET_DISTANCE = 2.0;
    public static final double SEARCH_RADIUS = 4.0;
    /** Alternative approach points around a noise that cannot be reached directly: two rings of eight. */
    public static final int APPROACH_CANDIDATES = 16;
    private static final double[] APPROACH_RINGS = {2.0, 4.0};
    public static final int SEARCH_POINTS = 4;
    public static final double SEARCH_STEP = 3.0;

    /** Block test handed in by the adapter; the pure code never sees a world. */
    @FunctionalInterface
    public interface Solid {
        boolean at(int x, int y, int z);
    }

    /**
     * Number of distinct solid blocks on the straight line between two points, sampled at no more than
     * {@link #MAX_RAY_SAMPLES} points (half a block apart for short lines, coarser for long ones) and capped at
     * {@link #MAX_WALL_BLOCKS}. The end points themselves are not sampled.
     */
    public static int solidBlocksBetween(double ax, double ay, double az, double bx, double by, double bz, Solid solid) {
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (solid == null || !(length > 1.0e-6) || Double.isInfinite(length)) return 0;
        int samples = (int) Math.min(MAX_RAY_SAMPLES, Math.max(1, Math.ceil(length / 0.5) - 1));
        int count = 0;
        int lastX = Integer.MIN_VALUE, lastY = 0, lastZ = 0;
        for (int i = 1; i <= samples; i++) {
            double t = (double) i / (samples + 1);
            int x = (int) Math.floor(ax + dx * t), y = (int) Math.floor(ay + dy * t), z = (int) Math.floor(az + dz * t);
            if (x == lastX && y == lastY && z == lastZ) continue;
            lastX = x;
            lastY = y;
            lastZ = z;
            if (solid.at(x, y, z) && ++count >= MAX_WALL_BLOCKS) return MAX_WALL_BLOCKS;
        }
        return count;
    }

    /** Hearing range left after the walls in between; never negative. */
    public static float muffledRange(float range, int solidBlocks) {
        if (range != range) return 0f;
        return Math.max(0f, range - Math.max(0, Math.min(MAX_WALL_BLOCKS, solidBlocks)) * WALL_ATTENUATION);
    }

    /** Loudness 0..1 heard at {@code distance} from a noise of the given range behind that many solid blocks. */
    public static float heardLoudness(float range, double distance, int solidBlocks) {
        float effective = muffledRange(range, solidBlocks);
        if (effective <= 0f || distance != distance || distance >= effective) return 0f;
        return (float) (1.0 - Math.max(0.0, distance) / effective);
    }

    public static boolean audible(float loudness) {
        return loudness >= HEARING_MIN_LOUDNESS;
    }

    /** Offset {dx, dz} of alternative approach point number {@code index}: eight directions on each ring. */
    public static double[] approachOffset(int index) {
        int i = Math.floorMod(index, APPROACH_CANDIDATES);
        double radius = APPROACH_RINGS[i / 8];
        double angle = Math.toRadians((i % 8) * 45.0 + (i / 8) * 22.5);
        return new double[] {Math.cos(angle) * radius, Math.sin(angle) * radius};
    }

    /** Offset {dx, dz} of search point number {@code step} for an individual; consecutive steps differ. */
    public static double[] searchOffset(long seed, int step) {
        double angle = Math.toRadians(Math.floorMod(seed, 360L) + Math.floorMod(step, SEARCH_POINTS) * 135.0);
        return new double[] {Math.cos(angle) * SEARCH_STEP, Math.sin(angle) * SEARCH_STEP};
    }

    /** Yaw in degrees to look along while standing and searching: a slow individual sweep. */
    public static float lookAroundDegrees(long seed, long now) {
        return (float) Math.floorMod(seed + now * 5L, 360L);
    }

    /**
     * What a monster without a target does about a sound. IDLE until it hears something; TURN towards it for a
     * moment; INVESTIGATE by walking there (directly, or via alternative approach points when the adapter
     * reports that no path exists) until its interest runs out; SEARCH around the place for a bounded time once
     * it has arrived; then IDLE again. Newer noises move the target and refresh the interest. Pure state: the
     * adapter reports distances and path results and reads back where to go.
     */
    public static final class Hearing {
        public enum Phase { IDLE, TURN, INVESTIGATE, SEARCH }

        private Phase phase = Phase.IDLE;
        private double x, y, z;
        private long lastNoiseTime = Long.MIN_VALUE;
        private long interestUntil;
        private long phaseUntil;
        private boolean direct = true;
        private int cursor;
        private int failures;
        private int searchStep;
        private int version;
        private boolean fromNoise;

        public Phase phase() { return phase; }
        public double x() { return x; }
        public double y() { return y; }
        public double z() { return z; }
        public long lastNoiseTime() { return lastNoiseTime; }
        public long interestUntil() { return interestUntil; }
        public long phaseUntil() { return phaseUntil; }
        public boolean direct() { return direct; }
        public int cursor() { return cursor; }
        /** Changes whenever the place to walk to changed, so the adapter knows to ask for a new path. */
        public int version() { return version; }
        /** True while the current interest was caused by a noise (not by a target that went out of sight). */
        public boolean fromNoise() { return fromNoise && phase != Phase.IDLE; }

        /** A noise the listener can hear. Returns false for one that is not newer than the last one accepted. */
        public boolean hear(double nx, double ny, double nz, long noiseTime, long now) {
            if (noiseTime <= lastNoiseTime || nx != nx || ny != ny || nz != nz) return false;
            double dx = nx - x, dy = ny - y, dz = nz - z;
            double moved = Math.sqrt(dx * dx + dy * dy + dz * dz);
            lastNoiseTime = noiseTime;
            interestUntil = now + HEARING_INTEREST_TICKS;
            fromNoise = true;
            switch (phase) {
                case IDLE -> {
                    target(nx, ny, nz);
                    phase = Phase.TURN;
                    phaseUntil = now + TURN_TICKS;
                }
                case TURN -> target(nx, ny, nz);
                case INVESTIGATE -> {
                    if (moved > RETARGET_DISTANCE) target(nx, ny, nz);
                }
                case SEARCH -> {
                    if (moved > SEARCH_RADIUS) {
                        target(nx, ny, nz);
                        phase = Phase.INVESTIGATE;
                    } else {
                        phaseUntil = now + SEARCH_TICKS;
                    }
                }
            }
            return true;
        }

        /** Walk to a known place without a noise (where a target was last seen), interested until {@code until}. */
        public void track(double tx, double ty, double tz, long until) {
            target(tx, ty, tz);
            phase = Phase.INVESTIGATE;
            interestUntil = until;
            fromNoise = false;
        }

        private void target(double tx, double ty, double tz) {
            x = tx;
            y = ty;
            z = tz;
            direct = true;
            failures = 0;
            version++;
        }

        /** Advances the phase; {@code distance} is the listener's distance to the target point. */
        public Phase update(long now, double distance) {
            switch (phase) {
                case TURN -> {
                    if (now >= phaseUntil) phase = Phase.INVESTIGATE;
                }
                case INVESTIGATE -> {
                    if (distance <= ARRIVE_DISTANCE) {
                        phase = Phase.SEARCH;
                        phaseUntil = now + SEARCH_TICKS;
                        searchStep = 0;
                        version++;
                    } else if (now >= interestUntil) {
                        phase = Phase.IDLE;
                    }
                }
                case SEARCH -> {
                    if (now >= phaseUntil) phase = Phase.IDLE;
                }
                default -> { }
            }
            return phase;
        }

        /** Point {x, y, z} to ask a path for: the target itself, or the current alternative around it. */
        public double[] approach() {
            if (direct) return new double[] {x, y, z};
            double[] offset = approachOffset(cursor);
            return new double[] {x + offset[0], y, z + offset[1]};
        }

        /** No complete path to the current approach point: try the next one. */
        public void pathFailed() {
            failures++;
            if (direct) {
                direct = false;
            } else {
                cursor = (cursor + 1) % APPROACH_CANDIDATES;
            }
        }

        /** True once the direct way and every alternative failed in a row. */
        public boolean exhausted() {
            return failures > APPROACH_CANDIDATES;
        }

        public void pathStarted() {
            failures = 0;
        }

        /** Arrived at an alternative point that is not the target: try the direct way again, then the next one. */
        public void arrivedAside() {
            if (!direct) cursor = (cursor + 1) % APPROACH_CANDIDATES;
            direct = true;
        }

        /** Point {x, y, z} to check next while searching. */
        public double[] searchPoint(long seed) {
            double[] offset = searchOffset(seed, searchStep);
            return new double[] {x + offset[0], y, z + offset[1]};
        }

        public void nextSearchPoint() {
            searchStep++;
        }

        public void stop() {
            phase = Phase.IDLE;
        }
    }

    // ---- Roaming -------------------------------------------------------------------------------------------

    public static final int ROAM_PAUSE_MIN_TICKS = 40;
    public static final int ROAM_PAUSE_MAX_TICKS = 100;
    /** Length of one roaming leg in blocks. */
    public static final double ROAM_LEG = 10.0;
    /** A roamer farther than this from where it started heads back, so groups do not drift away for ever. */
    public static final double ROAM_HOME_RADIUS = 24.0;
    public static final double ROAM_NEIGHBOUR_RANGE = 12.0;
    public static final double ROAM_COHESION_RADIUS = 6.0;
    public static final double ROAM_SEPARATION_RADIUS = 1.5;
    public static final double ROAM_GROUP_WEIGHT = 1.5;

    /**
     * Compass heading in degrees for roaming leg {@code leg} of an individual: its own base direction, swinging
     * by up to 60 degrees from leg to leg, plus a quarter turn for every time the way was blocked.
     */
    public static float roamHeading(long seed, int leg, int blockedTurns) {
        double base = Math.floorMod(seed, 360L);
        double swing = 60.0 * Math.sin(leg * 1.3 + Math.floorMod(seed >>> 9, 628L) / 100.0);
        return (float) Math.floorMod(Math.round(base + swing) + 90L * blockedTurns, 360L);
    }

    /** Pause between two roaming legs: individual and different from leg to leg, within the fixed bounds. */
    public static int roamPause(long seed, int leg) {
        long mixed = (seed ^ (leg * 0x9E3779B97F4A7C15L)) * 0xBF58476D1CE4E5B9L;
        return ROAM_PAUSE_MIN_TICKS + (int) Math.floorMod(mixed >>> 20, (long) (ROAM_PAUSE_MAX_TICKS - ROAM_PAUSE_MIN_TICKS + 1));
    }

    /**
     * Unit direction {x, z} of the next roaming leg: the heading, bent by the group vector (towards companions
     * that are too far, away from ones that are too close). Beyond the home radius the way home wins.
     */
    public static double[] roamDirection(float headingDegrees, double groupX, double groupZ, double homeDx, double homeDz) {
        double home = Math.sqrt(homeDx * homeDx + homeDz * homeDz);
        if (home > ROAM_HOME_RADIUS) return new double[] {homeDx / home, homeDz / home};
        double a = Math.toRadians(headingDegrees);
        double x = Math.cos(a), z = Math.sin(a);
        if (groupX == groupX && groupZ == groupZ) {
            x += groupX * ROAM_GROUP_WEIGHT;
            z += groupZ * ROAM_GROUP_WEIGHT;
        }
        double length = Math.sqrt(x * x + z * z);
        return length < 1.0e-6 ? new double[] {Math.cos(a), Math.sin(a)} : new double[] {x / length, z / length};
    }
}
