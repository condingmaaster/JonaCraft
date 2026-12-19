package io.github.codingjona.jonacraft.wildlife;

/**
 * Pure rules for deer families: growth of a calf, which parent becomes the mother, how a calf keeps to its mother,
 * how adults hold back for calves when the herd flees, which members of a natural herd are calves, and which adult
 * adopts an orphan. No Minecraft types; the adapter is {@code entity/DeerGoal} and {@code entity/DeerEntity}.
 *
 * <p>Distances are in blocks, times in game ticks. A calf is a deer with a negative vanilla age (-24000 at birth,
 * counting up to 0 like every vanilla baby animal).
 */
public final class DeerLogic {
    /** Vanilla baby start age: a calf takes one in-game day (20 minutes) to grow up unless fed. */
    public static final int GROWTH_TICKS = 24000;
    /** Render scale of the fawn model at birth and just before it becomes an adult. */
    public static final float FAWN_SCALE_BIRTH = 0.5f;
    public static final float FAWN_SCALE_GROWN = 0.72f;
    /** Hitbox scale of a calf relative to the adult (vanilla uses 0.5 for every baby). */
    public static final float CALF_HITBOX_SCALE = 0.6f;

    /** A calf walks back once it is farther than this from its mother, and stops when it is this close. */
    public static final double FOLLOW_START = 3.5;
    public static final double FOLLOW_STOP = 1.8;
    /** Beyond this the calf trots instead of walking. */
    public static final double FOLLOW_TROT = 8.0;
    /** A calf this far from its calm mother bleats for her (and she answers and comes back). */
    public static final double CALL_DISTANCE = 8.0;
    /** A calm mother walks back to a calf that is farther than this. */
    public static final double RETURN_DISTANCE = 8.0;
    /** A calf lies down next to a resting mother within this distance. */
    public static final double LIE_DISTANCE = 4.0;
    /** Flight: a calf this far behind slows the adult to a trot; beyond WAIT_LAG the adult stops and waits. */
    public static final double KEEP_LAG = 3.0;
    public static final double WAIT_LAG = 7.0;
    /** An adult never waits with the threat this close; it keeps going at a trot instead. */
    public static final double THREAT_CLOSE = 4.0;
    /** Without its mother for this long, an orphan calf looks for a foster mother. */
    public static final int MOTHER_LOST_TICKS = 100;
    /** Search range for a mother or foster mother. */
    public static final double MOTHER_RANGE = 24.0;
    /** Natural herds: chance per eligible member to be a calf; calves start between these ages. */
    public static final float NATURAL_CALF_CHANCE = 0.35f;
    public static final int NATURAL_CALF_AGE_MIN = -GROWTH_TICKS;
    public static final int NATURAL_CALF_AGE_MAX = -6000;
    /** Shortest gap between two calls of the same deer (calf bleat, mother's answer, alarm snort). */
    public static final int CALL_COOLDOWN_TICKS = 80;
    public static final int ALARM_COOLDOWN_TICKS = 200;

    /** What a calf does with respect to its mother. */
    public enum CalfMode { NO_MOTHER, STAY, FOLLOW, RUN_TO_MOTHER, LIE_BY }

    /** How an adult flees while a calf of its herd is behind it. */
    public enum FleeStep { RUN, SLOW, WAIT }

    private DeerLogic() {}

    /** Growth from 0 (newborn) to 1 (adult) for a vanilla age value. */
    public static float growth(int age) {
        if (age >= 0) return 1f;
        float g = 1f + age / (float) GROWTH_TICKS;
        return g < 0f ? 0f : g;
    }

    /** Render scale of the fawn model for a growth value; adults use the adult model at scale 1. */
    public static float fawnScale(float growth) {
        float g = Needs.unit(growth);
        return FAWN_SCALE_BIRTH + (FAWN_SCALE_GROWN - FAWN_SCALE_BIRTH) * g;
    }

    /** Synced growth in whole percent (0..100); the client only knows "baby" otherwise. */
    public static int growthPercent(int age) {
        return Math.round(growth(age) * 100f);
    }

    /**
     * Which parent is the mother of a bred calf: an adult without antlers (a doe) when exactly one parent has
     * none, otherwise the parent that was fed first ({@code a}). Returns 0 for {@code a}, 1 for {@code b}.
     */
    public static int chooseMother(boolean aAntlers, boolean bAntlers) {
        return aAntlers && !bAntlers ? 1 : 0;
    }

    /**
     * Mode of a calf. {@code motherDistance} is NaN or negative without a mother.
     * {@code wasFollowing}: the calf is already walking back (hysteresis between FOLLOW_START and FOLLOW_STOP).
     */
    public static CalfMode calfMode(double motherDistance, boolean motherFleeing, boolean motherResting,
                                    boolean ownThreat, boolean wasFollowing) {
        if (!(motherDistance >= 0)) return CalfMode.NO_MOTHER;
        if (motherFleeing || ownThreat) return CalfMode.RUN_TO_MOTHER;
        if (motherResting && motherDistance <= LIE_DISTANCE) return CalfMode.LIE_BY;
        if (motherDistance > FOLLOW_START || (wasFollowing && motherDistance > FOLLOW_STOP)) return CalfMode.FOLLOW;
        return CalfMode.STAY;
    }

    /** Gait of a calf for its mode and distance. */
    public static Locomotion.Gait calfGait(CalfMode mode, double motherDistance) {
        if (mode == CalfMode.RUN_TO_MOTHER) return Locomotion.Gait.SPRINT;
        return motherDistance > FOLLOW_TROT ? Locomotion.Gait.TROT : Locomotion.Gait.WALK;
    }

    /** Whether a calf calls for its mother: calm, separated, and its own call cooldown has passed. */
    public static boolean calfCalls(CalfMode mode, double motherDistance, long ticksSinceLastCall) {
        return (mode == CalfMode.FOLLOW || mode == CalfMode.NO_MOTHER)
                && (mode == CalfMode.NO_MOTHER || motherDistance > CALL_DISTANCE)
                && ticksSinceLastCall >= CALL_COOLDOWN_TICKS;
    }

    /**
     * How far a calf is "behind" an adult in flight: its distance to the adult if it is nearer the threat than
     * the adult is, else 0. Without a threat position (NaN) every calf counts by its plain distance.
     */
    public static double lagBehind(double adultX, double adultZ, double calfX, double calfZ,
                                   double threatX, double threatZ) {
        double d = Math.hypot(calfX - adultX, calfZ - adultZ);
        if (Double.isNaN(threatX) || Double.isNaN(threatZ)) return d;
        double adultToThreat = Math.hypot(threatX - adultX, threatZ - adultZ);
        double calfToThreat = Math.hypot(threatX - calfX, threatZ - calfZ);
        return calfToThreat < adultToThreat ? d : 0.0;
    }

    /**
     * Flight step of an adult. A calf more than WAIT_LAG behind makes it stop and wait unless the threat is within
     * THREAT_CLOSE; more than KEEP_LAG behind slows it to a trot. Mothers and other herd members use the same rule,
     * mothers with their own calf, the others with the herd's calf furthest behind.
     */
    public static FleeStep fleeStep(double calfLag, double threatDistance) {
        if (!(calfLag > KEEP_LAG)) return FleeStep.RUN;
        if (calfLag > WAIT_LAG && !(threatDistance <= THREAT_CLOSE)) return FleeStep.WAIT;
        return FleeStep.SLOW;
    }

    /** Speed modifier of an adult for a flight step; WAIT is 0 (stand and look back). */
    public static double fleeSpeed(FleeStep step, double runSpeed) {
        return switch (step) {
            case RUN -> runSpeed;
            case SLOW -> Math.min(runSpeed, Locomotion.Gait.TROT.speed());
            case WAIT -> 0.0;
        };
    }

    /** A calm mother walks back to her calf when it is farther than RETURN_DISTANCE. */
    public static boolean motherReturns(double calfDistance) {
        return calfDistance > RETURN_DISTANCE;
    }

    /**
     * Natural herd spawning: whether member {@code index} (0-based, in spawn order) is a calf. The first member is
     * always an adult; a calf needs an adult doe in the herd that has no calf yet ({@code freeDoes > 0});
     * {@code roll} is uniform in [0, 1).
     */
    public static boolean naturalCalf(int index, int freeDoes, float roll) {
        return index > 0 && freeDoes > 0 && roll < NATURAL_CALF_CHANCE;
    }

    /** Starting age of a naturally spawned calf for a uniform roll in [0, 1). */
    public static int naturalCalfAge(float roll) {
        float r = roll < 0f ? 0f : roll >= 1f ? 0.999f : roll;
        return NATURAL_CALF_AGE_MIN + (int) ((NATURAL_CALF_AGE_MAX - NATURAL_CALF_AGE_MIN) * r);
    }

    /**
     * Foster mother for an orphan: the nearest adult without antlers within MOTHER_RANGE, otherwise the nearest
     * adult within range. Returns the index or -1. Arrays are read up to {@code count}.
     */
    public static int pickFoster(double[] distance, boolean[] adult, boolean[] antlers, int count) {
        int doe = -1, any = -1;
        int n = Math.min(count, Math.min(distance.length, Math.min(adult.length, antlers.length)));
        for (int i = 0; i < n; i++) {
            double d = distance[i];
            if (!adult[i] || !(d <= MOTHER_RANGE)) continue;
            if (any < 0 || d < distance[any]) any = i;
            if (!antlers[i] && (doe < 0 || d < distance[doe])) doe = i;
        }
        return doe >= 0 ? doe : any;
    }
}
