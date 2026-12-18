package io.github.codingjona.jonacraft.wildlife;

/**
 * Pure decision helpers for small perching birds: activity schedule, flee threshold, perch scoring, call timing,
 * the state transition table and the local population cap. No Minecraft types; the entity adapter injects facts.
 */
public final class BirdLogic {
    public enum State { FLYING, PERCHED, SINGING, ROOSTING, FLEEING, GROUND, DRUMMING }

    /** What a sampled block column offers as a landing place. */
    public enum PerchKind { NONE, LEAVES, LOG_TOP, LOG_SIDE, GROUND }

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
            return new Profile("jonacraft:woodpecker", false, true, 6.0, 100, 300, 30, 300, 900, 10, 3, 0f, 4);
        }

        public static Profile owl() {
            return new Profile("jonacraft:owl", true, false, 4.0, 300, 900, 50, 600, 1800, 12, 2, 0f, 8);
        }

        public static Profile raven() {
            return new Profile("jonacraft:raven", false, false, 10.0, 400, 1200, 30, 300, 900, 14, 3, 0.3f, 8);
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
            if (kind != PerchKind.LOG_SIDE || heightAboveGround < 2) return -1f;
            base = 1f;
        } else {
            switch (kind) {
                case LEAVES -> base = 1f;
                case LOG_TOP -> base = 0.7f;
                default -> { return -1f; }
            }
            if (heightAboveGround < 1) return -1f;
        }
        float heightFit = ground ? 0f
                : 0.4f * (1f - Math.min(1f, Math.abs(heightAboveGround - profile.preferredHeight()) / 8f));
        float homeFit = 0.3f * (1f - (float) Math.min(1.0, distanceFromHome / profile.homeRadius()));
        return base + heightFit + homeFit - (justLeft ? 0.9f : 0f);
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
