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
    /** With the threat this close an adult never holds back for a calf: full run. */
    public static final double THREAT_CLOSE = 4.0;
    /**
     * A calf whose mother is known dead (or that never had one) looks for a foster mother after this long, and
     * retries this often while nobody suitable is near.
     */
    public static final int MOTHER_LOST_TICKS = 100;
    /** A calf whose mother is merely out of reach (unloaded, other dimension) waits this long before adopting. */
    public static final int MOTHER_ABSENT_ADOPT_TICKS = 6000;
    /** Search range for a mother or foster mother. */
    public static final double MOTHER_RANGE = 24.0;
    /** Natural herds: chance per eligible member to be a calf; calves start between these ages. */
    public static final float NATURAL_CALF_CHANCE = 0.35f;
    public static final int NATURAL_CALF_AGE_MIN = -GROWTH_TICKS;
    public static final int NATURAL_CALF_AGE_MAX = -6000;
    /** Shortest gap between two calls of the same deer (calf bleat, mother's answer, alarm snort). */
    public static final int CALL_COOLDOWN_TICKS = 80;
    public static final int ALARM_COOLDOWN_TICKS = 200;
    /**
     * A fleeing deer spreads alarm only this long after it last perceived the threat itself. Without the limit a
     * herd whose members were all startled at once (a loud noise woke them) alarmed each other for ever.
     */
    public static final long FIRST_HAND_TICKS = 100;

    /** Whether a fleeing herd member that last perceived the threat itself at {@code seen} still spreads alarm. */
    public static boolean firstHandAlarm(long seen, long now) {
        return seen != Long.MIN_VALUE && seen <= now && now - seen <= FIRST_HAND_TICKS;
    }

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

    /** An orphan calls this many times (gaps doubling from CALL_COOLDOWN_TICKS), then only its normal ambient. */
    public static final int ORPHAN_CALLS = 3;

    /**
     * Whether a calf calls for its mother. A calf following a mother farther than CALL_DISTANCE calls every
     * CALL_COOLDOWN_TICKS (she answers and comes). An orphan ({@code NO_MOTHER}) calls only ORPHAN_CALLS times in
     * total, the gap doubling each time ({@code orphanCalls} = calls made since it lost its mother; the adapter
     * resets it when a mother is found again).
     */
    public static boolean calfCalls(CalfMode mode, double motherDistance, long ticksSinceLastCall, int orphanCalls) {
        if (mode == CalfMode.NO_MOTHER) {
            if (orphanCalls < 0 || orphanCalls >= ORPHAN_CALLS) return false;
            return ticksSinceLastCall >= (long) CALL_COOLDOWN_TICKS << orphanCalls;
        }
        return mode == CalfMode.FOLLOW && motherDistance > CALL_DISTANCE && ticksSinceLastCall >= CALL_COOLDOWN_TICKS;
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

    /** Hard cap of one wait of a mother for her calf, and the pause after a hold that ended without the calf. */
    public static final int WAIT_CAP_TICKS = 60;
    public static final int HOLD_COOLDOWN_TICKS = 200;
    /** Herd members slow down for somebody else's calf only this long (they never stop for it). */
    public static final int OTHER_SLOW_TICKS = 40;
    /** A hold ends at once when the threat came this much closer since the hold began. */
    public static final double CLOSING_DELTA = 1.5;
    /** A calf that did not get this much nearer to the adult within PROGRESS_WINDOW_TICKS holds nobody. */
    public static final double PROGRESS_MIN = 0.5;
    public static final int PROGRESS_WINDOW_TICKS = 20;

    /** Why an adult does (or no longer does) hold back for a calf; shown by inspect. */
    public enum HoldReason { NO_CALF, HURT, CALF_HELD, COOLDOWN, THREAT_CLOSE, CLOSING, OTHERS_CALF_TIME, WAIT_CAP,
        WAITING, SLOWING }

    /** Result of {@link #fleeStep}. */
    public record Flee(FleeStep step, HoldReason reason) {}

    /**
     * Flight step of an adult while a calf of its herd is behind it (re-evaluated every tick of a flight).
     *
     * <p>A full run whenever: no calf is more than KEEP_LAG behind; the adult or a herd member near it was hurt
     * during this flight ({@code herdHurt}); the calf cannot come ({@code calfFree} false: leashed, riding, or not
     * getting nearer); the post-hold cooldown runs; the threat is within THREAT_CLOSE or came CLOSING_DELTA closer
     * since the hold began ({@code threatAtHoldStart}, NaN if unknown). Otherwise: only the calf's own mother
     * ({@code ownCalf}) stops and waits, for at most WAIT_CAP_TICKS in total ({@code waitTicks}) and only beyond
     * WAIT_LAG, otherwise she trots; any other adult trots for at most OTHER_SLOW_TICKS ({@code holdTicks}).
     */
    public static Flee fleeStep(double calfLag, double threatDistance, boolean ownCalf, boolean calfFree,
                                boolean herdHurt, boolean cooldown, double threatAtHoldStart, long holdTicks,
                                long waitTicks) {
        if (!(calfLag > KEEP_LAG)) return new Flee(FleeStep.RUN, HoldReason.NO_CALF);
        if (herdHurt) return new Flee(FleeStep.RUN, HoldReason.HURT);
        if (!calfFree) return new Flee(FleeStep.RUN, HoldReason.CALF_HELD);
        if (cooldown) return new Flee(FleeStep.RUN, HoldReason.COOLDOWN);
        if (threatDistance <= THREAT_CLOSE) return new Flee(FleeStep.RUN, HoldReason.THREAT_CLOSE);
        if (threatAtHoldStart - threatDistance >= CLOSING_DELTA) return new Flee(FleeStep.RUN, HoldReason.CLOSING);
        if (!ownCalf) {
            return holdTicks < OTHER_SLOW_TICKS ? new Flee(FleeStep.SLOW, HoldReason.SLOWING)
                    : new Flee(FleeStep.RUN, HoldReason.OTHERS_CALF_TIME);
        }
        if (calfLag > WAIT_LAG) {
            return waitTicks < WAIT_CAP_TICKS ? new Flee(FleeStep.WAIT, HoldReason.WAITING)
                    : new Flee(FleeStep.RUN, HoldReason.WAIT_CAP);
        }
        return new Flee(FleeStep.SLOW, HoldReason.SLOWING);
    }

    /** A hold that ends while the calf is still behind (not because it caught up) starts the cooldown. */
    public static boolean startsCooldown(FleeStep before, Flee now) {
        return before != FleeStep.RUN && now.step() == FleeStep.RUN && now.reason() != HoldReason.NO_CALF;
    }

    /** Whether a calf got nearer to the adult over one progress window (lag sampled at its start and now). */
    public static boolean progressing(double lagAtWindowStart, double lagNow) {
        return lagAtWindowStart - lagNow >= PROGRESS_MIN;
    }

    /** Speed modifier of an adult for a flight step; WAIT is 0 (stand and look back). */
    public static double fleeSpeed(FleeStep step, double runSpeed) {
        return switch (step) {
            case RUN -> runSpeed;
            case SLOW -> Math.min(runSpeed, Locomotion.Gait.TROT.speed());
            case WAIT -> 0.0;
        };
    }

    /**
     * Whether a calf without a reachable mother adopts now. {@code hasMotherId}: it still knows a mother;
     * {@code motherDead}: she was seen dying or killed; {@code absentTicks}: how long she has been out of reach.
     * A known, living mother keeps her calf for MOTHER_ABSENT_ADOPT_TICKS; a dead or unknown one for
     * MOTHER_LOST_TICKS.
     */
    public static boolean shouldAdopt(boolean hasMotherId, boolean motherDead, long absentTicks) {
        long limit = hasMotherId && !motherDead ? MOTHER_ABSENT_ADOPT_TICKS : MOTHER_LOST_TICKS;
        return absentTicks >= limit;
    }

    /**
     * A following calf that has neither come CALF_MIN_PROGRESS closer to its mother nor moved CALF_MIN_MOVE itself
     * within CALF_STUCK_TICKS is stuck (the second condition keeps a calf trailing a walking mother from counting).
     */
    public static final double CALF_MIN_PROGRESS = 0.5;
    public static final double CALF_MIN_MOVE = 1.0;
    public static final int CALF_STUCK_TICKS = 40;
    /** A stuck calf steps this far sideways (and SIDESTEP_AHEAD forwards) before it heads for its mother again. */
    public static final double SIDESTEP_WIDTH = 2.0;
    public static final double SIDESTEP_AHEAD = 1.0;
    /** Longest a sidestep walk may take before the calf heads for its mother again. */
    public static final int SIDESTEP_TICKS = 40;

    /**
     * Whether a calf walking to its mother is stuck: in {@code elapsed} ticks since the reference distance was taken
     * it has not come CALF_MIN_PROGRESS closer, and has itself moved less than CALF_MIN_MOVE ({@code moved}). Paths
     * ignore mobs, so a calf walking straight at a mob without AI (or a boat, a minecart) would otherwise press
     * against it for ever, and one walking at a standing herd member would shove it along slowly.
     */
    public static boolean calfStuck(double referenceDistance, double distance, double moved, long elapsed) {
        if (!(referenceDistance >= 0) || !(distance >= 0) || elapsed < CALF_STUCK_TICKS) return false;
        return referenceDistance - distance < CALF_MIN_PROGRESS && moved < CALF_MIN_MOVE;
    }

    /**
     * Offset {x, z} of a sidestep point from the calf: SIDESTEP_WIDTH to one side ({@code side} +1 left, -1 right of
     * the way to the mother) and SIDESTEP_AHEAD forwards. {@code dx, dz} is the way from calf to mother.
     */
    public static double[] sidestep(double dx, double dz, int side) {
        double length = Math.sqrt(dx * dx + dz * dz);
        if (!(length > 1.0e-6)) return new double[] {SIDESTEP_WIDTH * (side < 0 ? -1 : 1), 0.0};
        double fx = dx / length, fz = dz / length;
        double s = side < 0 ? -1.0 : 1.0;
        // Left of (fx, fz) is (-fz, fx).
        return new double[] {fx * SIDESTEP_AHEAD - fz * SIDESTEP_WIDTH * s, fz * SIDESTEP_AHEAD + fx * SIDESTEP_WIDTH * s};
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
     * Foster mother for an orphan, among all candidates within MOTHER_RANGE (in any order): the nearest doe (adult
     * without antlers) that has no calf of her own, else the nearest doe, else the nearest adult without a calf,
     * else the nearest adult. Returns the index or -1. Arrays are read up to {@code count}.
     */
    public static int pickFoster(double[] distance, boolean[] adult, boolean[] antlers, boolean[] hasCalf, int count) {
        int freeDoe = -1, doe = -1, freeAny = -1, any = -1;
        int n = Math.min(Math.min(count, distance.length), Math.min(adult.length, Math.min(antlers.length, hasCalf.length)));
        for (int i = 0; i < n; i++) {
            double d = distance[i];
            if (!adult[i] || !(d <= MOTHER_RANGE)) continue;
            if (any < 0 || d < distance[any]) any = i;
            if (!hasCalf[i] && (freeAny < 0 || d < distance[freeAny])) freeAny = i;
            if (antlers[i]) continue;
            if (doe < 0 || d < distance[doe]) doe = i;
            if (!hasCalf[i] && (freeDoe < 0 || d < distance[freeDoe])) freeDoe = i;
        }
        return freeDoe >= 0 ? freeDoe : doe >= 0 ? doe : freeAny >= 0 ? freeAny : any;
    }
}
