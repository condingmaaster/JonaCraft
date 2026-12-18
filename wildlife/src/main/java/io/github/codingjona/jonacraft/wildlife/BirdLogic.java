package io.github.codingjona.jonacraft.wildlife;

/**
 * Pure decision helpers for small perching birds: activity schedule, flee threshold, perch scoring, call timing,
 * the state transition table and the local population cap. No Minecraft types; the entity adapter injects facts.
 */
public final class BirdLogic {
    public enum State { FLYING, PERCHED, SINGING, ROOSTING, FLEEING, GROUND, DRUMMING }

    /** What a sampled block column offers as a landing place. */
    public enum PerchKind { NONE, LEAVES, LOG_TOP, LOG_SIDE, GROUND, POST }

    /** Events the adapter reports for one decision step. */
    public record Facts(boolean awake, boolean threatened, boolean arrived, boolean timerExpired, boolean hasPerch,
                        boolean callDue, boolean wantsGround) {}

    /**
     * Per-species tuning. Distances in blocks, durations in game ticks. {@code fleeDistance} applies to
     * non-sneaking players only; {@code clings} birds perch on trunk sides and drum instead of singing.
     */
    public record Profile(String id, boolean nocturnal, boolean clings, double fleeDistance,
                          int callMinTicks, int callMaxTicks, int callPoseTicks, int perchMinTicks, int perchMaxTicks,
                          int homeRadius, int localCap, float groundChance, int preferredHeight) {
        public Profile {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("bird id");
            fleeDistance = fleeDistance != fleeDistance ? 0.0 : Math.max(0.0, Math.min(32.0, fleeDistance));
            callMinTicks = Math.max(20, callMinTicks);
            callMaxTicks = Math.max(callMinTicks, callMaxTicks);
            callPoseTicks = Math.max(1, Math.min(callMinTicks, callPoseTicks));
            perchMinTicks = Math.max(20, perchMinTicks);
            perchMaxTicks = Math.max(perchMinTicks, perchMaxTicks);
            homeRadius = Math.max(2, Math.min(24, homeRadius));
            localCap = Math.max(1, Math.min(32, localCap));
            groundChance = Needs.unit(groundChance);
            preferredHeight = Math.max(0, Math.min(32, preferredHeight));
        }

        public static Profile songbird() {
            return new Profile("jonacraft:songbird", false, false, 5.0, 120, 360, 40, 200, 700, 10, 6, 0f, 4);
        }

        public static Profile woodpecker() {
            return new Profile("jonacraft:woodpecker", false, true, 6.0, 240, 600, 40, 500, 1200, 12, 2, 0f, 5);
        }

        public static Profile owl() {
            return new Profile("jonacraft:owl", true, false, 3.0, 300, 900, 60, 600, 1800, 12, 2, 0f, 8);
        }

        public static Profile raven() {
            return new Profile("jonacraft:raven", false, false, 10.0, 400, 1200, 30, 300, 900, 14, 3, 0.35f, 8);
        }
    }

    public static final int DAY_LENGTH = 24000;
    /** Diurnal birds are up from shortly before sunrise until dusk. */
    public static final int DAWN = 23000;
    public static final int DUSK = 12500;
    /** Nocturnal birds are up between nightfall and the first light. */
    public static final int NIGHTFALL = 13000;
    public static final int FIRST_LIGHT = 22800;
    public static final int MAX_FLIGHT_TICKS = 240;
    public static final int FLEE_TICKS = 80;
    public static final int POPULATION_RADIUS = 24;
    /** Drum rolls come in bursts of this many, a few seconds apart, with the profile's long pause between. */
    public static final int DRUM_BURST = 3;
    public static final int DRUM_GAP_MIN = 50;
    public static final int DRUM_GAP_MAX = 90;
    /** A trunk must stand this far clear of the ground before a clinging bird uses it. */
    public static final int MIN_TRUNK = 4;
    public static final int MIN_CLING_HEIGHT = 3;
    public static final int MAX_CLING_HEIGHT = 8;
    /** A clinging bird that found no trunk rests only briefly in the canopy before it looks again. */
    public static final int FALLBACK_PERCH_TICKS = 100;
    /** Prime larger than any home square's side, hence coprime with its area: the sweep visits every column. */
    static final long SWEEP_STEP = 271;
    public static final int GROUND_MIN_TICKS = 240;
    public static final int GROUND_MAX_TICKS = 520;
    public static final int STROLL_MIN_TICKS = 30;
    public static final int STROLL_MAX_TICKS = 90;
    /** Nocturnal birds keep an eye on players inside this distance while awake on a perch. */
    public static final double WATCH_DISTANCE = 12.0;

    private BirdLogic() {}

    /** Whether the species is active at this time of day; rain sends every species to roost. */
    public static boolean awake(Profile profile, long dayTime, boolean raining) {
        if (raining) return false;
        int t = (int) Math.floorMod(dayTime, (long) DAY_LENGTH);
        return profile.nocturnal() ? t >= NIGHTFALL && t < FIRST_LIGHT : t >= DAWN || t < DUSK;
    }

    /** A player triggers flight inside the flee distance unless sneaking; roosting birds tolerate half of it. */
    public static boolean fleeTriggered(Profile profile, double distance, boolean sneaking, State state) {
        if (sneaking || distance != distance || distance < 0) return false;
        double limit = state == State.ROOSTING ? profile.fleeDistance() * 0.5 : profile.fleeDistance();
        return distance < limit;
    }

    /**
     * The transition table. Threat always wins; a bird without a perch flies to find one; a perched bird calls
     * when a call is due and it is awake, moves on when its perch timer runs out, and roosts when not awake.
     */
    public static State next(Profile profile, State current, Facts f) {
        if (f.threatened()) return State.FLEEING;
        switch (current) {
            case FLEEING:
                return f.timerExpired() || f.arrived() ? State.FLYING : State.FLEEING;
            case FLYING:
                if (!f.hasPerch()) return State.FLYING;
                if (!f.arrived()) return State.FLYING;
                if (!f.awake()) return State.ROOSTING;
                return f.wantsGround() ? State.GROUND : State.PERCHED;
            case ROOSTING:
                if (!f.hasPerch()) return State.FLYING;
                return f.awake() ? State.PERCHED : State.ROOSTING;
            case GROUND:
                if (!f.awake() || f.timerExpired()) return State.FLYING;
                return State.GROUND;
            case SINGING:
            case DRUMMING:
                if (!f.hasPerch()) return State.FLYING;
                if (!f.awake()) return State.ROOSTING;
                return f.timerExpired() ? State.PERCHED : current;
            default:
                if (!f.hasPerch()) return State.FLYING;
                if (!f.awake()) return State.ROOSTING;
                if (f.callDue()) return profile.clings() ? State.DRUMMING : State.SINGING;
                return f.timerExpired() ? State.FLYING : State.PERCHED;
        }
    }

    /**
     * Desirability of a sampled perch, higher is better, negative means unusable. Clinging species only accept
     * trunk sides; others prefer leaves, then log tops. Height near the species' preference and closeness to
     * home score well; the perch the bird just left is penalised so it actually moves.
     */
    public static float perchScore(Profile profile, PerchKind kind, int heightAboveGround, double distanceFromHome,
                                   boolean justLeft, boolean ground) {
        if (kind == PerchKind.NONE) return -1f;
        if (distanceFromHome != distanceFromHome || distanceFromHome > profile.homeRadius() + 0.5) return -1f;
        float base;
        if (ground) {
            if (kind != PerchKind.GROUND) return -1f;
            base = 0.6f;
        } else if (profile.clings()) {
            if (kind != PerchKind.LOG_SIDE || heightAboveGround < MIN_CLING_HEIGHT) return -1f;
            base = 1f;
        } else {
            switch (kind) {
                case LEAVES -> base = 1f;
                case LOG_TOP, POST -> base = 0.7f;
                default -> { return -1f; }
            }
            if (heightAboveGround < 1) return -1f;
        }
        float heightFit = ground ? 0f
                : 0.4f * (1f - Math.min(1f, Math.abs(heightAboveGround - profile.preferredHeight()) / 8f));
        float homeFit = 0.3f * (1f - (float) Math.min(1.0, distanceFromHome / profile.homeRadius()));
        return base + heightFit + homeFit - (justLeft ? 0.9f : 0f);
    }

    /** Preferred perch heights above the ground, inclusive, for a species that does not cling. */
    public record Band(int low, int high) {
        public boolean contains(int height) { return height >= low && height <= high; }
        /** Blocks outside the band, 0 inside it. */
        public int miss(int height) { return height < low ? low - height : height > high ? height - high : 0; }
    }

    /** Songbirds sit low and mid, ravens mid to high (and walk the ground), owls mid to high. */
    public static Band band(Profile profile) {
        if (profile.nocturnal()) return new Band(4, 12);
        if (profile.groundChance() > 0f) return new Band(3, 10);
        return new Band(1, 6);
    }

    /** Highest block above the ground a perch probe looks at; bounds the per-column block reads. */
    public static final int LOW_PROBE = 12;
    /** Short ground forays of songbirds: a few seconds of hopping before going back to a perch. */
    public static final int FORAGE_MIN_TICKS = 60;
    public static final int FORAGE_MAX_TICKS = 140;
    public static final float FORAGE_CHANCE = 0.25f;
    /** Cruise this far above the highest ground, stump or rock under the flight line. */
    public static final double CRUISE_CLEARANCE = 1.5;
    /** The low route may rise at most this far above its base before it counts as blocked. */
    public static final int MAX_RISE = 3;
    /** Sideways waypoint offsets tried in order when the direct low line is blocked. */
    public static final double[] SIDE_OFFSETS = {2.5, -2.5, 5.0, -5.0};
    /** Route choices in fallback order: the direct low line, then each side offset, then over the canopy. */
    public static final int ROUTE_DIRECT = 0;
    public static final int ROUTE_OVER_CANOPY = -1;

    /**
     * Desirability of a perch for a bird that does not cling, with the low-flight preference: a perch whose
     * height above the ground lies in the species' {@link #band} scores well, one outside it loses a little per
     * block, and a canopy top (open sky above, the old default) is only a fallback. The owl's day roost is the
     * exception: asleep it prefers the canopy. Ground and clinging birds score exactly as {@link #perchScore}.
     */
    public static float perchScoreLow(Profile profile, PerchKind kind, int heightAboveGround, double distanceFromHome,
                                      boolean justLeft, boolean ground, boolean canopy, boolean roosting) {
        float old = perchScore(profile, kind, heightAboveGround, distanceFromHome, justLeft, ground);
        if (old < 0f || ground || profile.clings()) return old;
        Band band = band(profile);
        float fit = 0.6f - Math.min(0.6f, band.miss(heightAboveGround) * 0.12f);
        float canopyFit = canopy ? (roosting && profile.nocturnal() ? 0.6f : -0.5f) : 0f;
        return Math.max(0f, old + fit + canopyFit);
    }

    /** Whether visit number {@code n} is a short ground foray: songbird-like species only, awake only. */
    public static boolean wantsForage(Profile profile, long seed, long n, boolean awake) {
        if (!awake || profile.nocturnal() || profile.clings() || profile.groundChance() > 0f) return false;
        return roll(seed ^ 0x6A09E667L, n) < FORAGE_CHANCE;
    }

    /** Deterministic length of foray number {@code n}: a few seconds. */
    public static int forageDuration(long seed, long n) {
        return range(seed, n * 2 + 13, FORAGE_MIN_TICKS, FORAGE_MAX_TICKS);
    }

    /**
     * Base cruise height of a low flight: level with the landing place (a touch above it) so the bird arrives
     * from the side instead of dropping through cover, and at least {@link #CRUISE_CLEARANCE} above the ground
     * there. The adapter adds the smallest rise that clears the line ({@link #cruiseRise}).
     */
    public static double cruiseBase(double targetY, double groundY) {
        if (targetY != targetY) return groundY + CRUISE_CLEARANCE;
        if (groundY != groundY) return targetY + 0.3;
        return Math.max(targetY + 0.3, groundY + CRUISE_CLEARANCE);
    }

    /**
     * Smallest rise (0..{@link #MAX_RISE}) at which every sampled point of the line is free, given for each
     * sample the lowest free rise above the base (or -1 when no rise up to the limit is free); -1 when blocked.
     */
    public static int cruiseRise(int[] freeRise, int count) {
        int rise = 0;
        for (int i = 0; i < Math.min(count, freeRise.length); i++) {
            if (freeRise[i] < 0 || freeRise[i] > MAX_RISE) return -1;
            rise = Math.max(rise, freeRise[i]);
        }
        return rise;
    }

    /**
     * Which route to take given whether the direct line and each side offset (in {@link #SIDE_OFFSETS} order)
     * are clear: {@link #ROUTE_DIRECT}, {@code 1 + i} for side offset i, or {@link #ROUTE_OVER_CANOPY}.
     */
    public static int chooseRoute(boolean directClear, boolean[] sideClear) {
        if (directClear) return ROUTE_DIRECT;
        for (int i = 0; i < Math.min(sideClear.length, SIDE_OFFSETS.length); i++) if (sideClear[i]) return 1 + i;
        return ROUTE_OVER_CANOPY;
    }

    /** Index of the best non-negative score, first wins on ties; -1 when nothing is usable. */
    public static int selectPerch(float[] scores, int count) {
        int best = -1;
        for (int i = 0; i < Math.min(count, scores.length); i++) {
            if (scores[i] >= 0f && (best < 0 || scores[i] > scores[best])) best = i;
        }
        return best;
    }

    /** Deterministic pause before call number {@code n}, within the profile's interval. */
    public static int callDelay(Profile profile, long seed, long n) {
        return range(seed, n * 2 + 1, profile.callMinTicks(), profile.callMaxTicks());
    }

    /**
     * How many blocks above the ground a clinging bird holds on to a trunk whose exposed length is
     * {@code trunkLength}: several blocks up, below the crown, varied by {@code salt}; -1 for a trunk too short.
     */
    public static int clingHeight(int trunkLength, long salt) {
        if (trunkLength < MIN_TRUNK) return -1;
        int highest = Math.min(MAX_CLING_HEIGHT, trunkLength - 1);
        if (highest <= MIN_CLING_HEIGHT) return MIN_CLING_HEIGHT;
        return MIN_CLING_HEIGHT + (int) Math.floorMod(mix(salt), (long) (highest - MIN_CLING_HEIGHT + 1));
    }

    /**
     * Column of the home square examined as sample {@code i} of search round {@code round}, as an index into
     * the {@code (2 * radius + 1)^2} columns (x = index % side, z = index / side). Successive samples walk one
     * fixed scattered permutation of the square, so a clinging bird that keeps looking has examined every
     * column exactly once after {@code area / samples} rounds instead of hoping for a random hit.
     */
    public static int sweepIndex(long seed, long round, int i, int samples, int radius) {
        long side = 2L * Math.max(1, radius) + 1, area = side * side;
        long position = Math.floorMod(round, area) * Math.max(1, samples) + i;
        return (int) Math.floorMod(position * SWEEP_STEP + Math.floorMod(seed, area), area);
    }

    /**
     * Pause before drum roll number {@code n} (the first roll is 0): rolls come in bursts of
     * {@link #DRUM_BURST} separated by a few seconds; between bursts the profile's call interval applies.
     */
    public static int drumDelay(Profile profile, long seed, long n) {
        if (Math.floorMod(n, (long) DRUM_BURST) != 0) return range(seed, n * 2 + 1, DRUM_GAP_MIN, DRUM_GAP_MAX);
        return callDelay(profile, seed, n);
    }

    /** Pause before the next call of either kind: drum bursts for clinging species, single calls otherwise. */
    public static int nextCallDelay(Profile profile, long seed, long n) {
        return profile.clings() ? drumDelay(profile, seed, n) : callDelay(profile, seed, n);
    }

    /** Whether visit number {@code n} is spent on the ground instead of a perch; never when not awake. */
    public static boolean wantsGround(Profile profile, long seed, long n, boolean awake) {
        return awake && profile.groundChance() > 0f && roll(seed, n) < profile.groundChance();
    }

    /** Deterministic length of ground visit number {@code n}. */
    public static int groundDuration(long seed, long n) {
        return range(seed, n * 2 + 7, GROUND_MIN_TICKS, GROUND_MAX_TICKS);
    }

    /** Ticks from one short ground walk to the next: a walk of a second or two and a pause to look around. */
    public static int strollDelay(long seed, long n) {
        return range(seed, n * 2 + 11, STROLL_MIN_TICKS, STROLL_MAX_TICKS);
    }

    /**
     * Whether a nocturnal bird turns its head to watch a player: only awake on a perch (also while calling)
     * and only inside {@link #WATCH_DISTANCE}. Sleeping, flying and diurnal birds never do.
     */
    public static boolean watches(Profile profile, State state, double distance, boolean awake) {
        if (!profile.nocturnal() || !awake || distance != distance || distance < 0) return false;
        return (state == State.PERCHED || state == State.SINGING) && distance <= WATCH_DISTANCE;
    }

    /** Stay on a fallback canopy perch: short, so a clinging bird soon samples for a trunk again. */
    public static int fallbackPerchDuration(Profile profile) {
        return Math.min(profile.perchMinTicks(), FALLBACK_PERCH_TICKS);
    }

    /** Deterministic stay on perch number {@code n}. */
    public static int perchDuration(Profile profile, long seed, long n) {
        return range(seed, n * 2, profile.perchMinTicks(), profile.perchMaxTicks());
    }

    /** Deterministic unit roll for per-visit choices such as landing on the ground. */
    public static float roll(long seed, long n) {
        return (mix(seed ^ mix(n + 0x5DEECE66DL)) >>> 40) / (float) (1 << 24);
    }

    /** True while another bird of the species may be added near a position that already holds {@code count}. */
    public static boolean capAllows(Profile profile, int count) {
        return count >= 0 && count < profile.localCap();
    }

    /**
     * Whether a naturally spawned bird removes itself: only when its neighbourhood (itself included) exceeds
     * the cap and it ranks last in a stable order. One bird per neighbourhood and check, so a cluster shrinks
     * one at a time and never below the cap.
     */
    public static boolean shouldCull(Profile profile, int countIncludingSelf, int rankAmongNeighbours) {
        return countIncludingSelf > profile.localCap() && rankAmongNeighbours == countIncludingSelf - 1;
    }

    private static int range(long seed, long stream, int min, int max) {
        if (max <= min) return min;
        return min + (int) Math.floorMod(mix(seed ^ mix(stream)), (long) (max - min + 1));
    }

    // SplitMix64 finalizer.
    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
