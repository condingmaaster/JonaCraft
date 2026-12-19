package io.github.codingjona.jonacraft.wildlife;

/**
 * Pure rules for the careful additions to dolphins and squid (when a dolphin that strayed from its pod swims back,
 * which way a squid drifts away from a threat) and to drowned and guardians (when a noise is followed, when a
 * trident drowned backs off). No Minecraft types; the entity goals only gather the numbers.
 */
public final class WaterLogic {
    /**
     * Dolphins within this radius count as the pod; the nearest {@link #POD_MEMBERS} of at most
     * {@link #POD_CANDIDATES} found define its centre (with more than eight dolphins in range the candidates are
     * whichever the query returns first).
     */
    public static final double POD_RADIUS = 24.0;
    public static final int POD_MEMBERS = 4;
    public static final int POD_CANDIDATES = 8;
    /** A dolphin farther than this from the pod centre is a straggler and swims back. */
    public static final double POD_STRAY = 10.0;
    /** The return ends this close to the (moving) pod centre. */
    public static final double POD_ARRIVED = 5.0;
    public static final int POD_MAX_TICKS = 100;
    public static final int POD_COOLDOWN_TICKS = 200;
    public static final double POD_SPEED = 1.2;
    /** Never start with less air than this (vanilla breathing starts below 140 of 4800). */
    public static final int POD_MIN_AIR = 1200;

    /** Squid: a player this close (or half as close while sneaking) or a predator this close makes it drift away. */
    public static final double SQUID_PLAYER = 6.0;
    public static final double SQUID_PREDATOR = 8.0;
    /** Horizontal drift speed in the squid's own movement-vector units (vanilla random swim uses 0.2). */
    public static final double SQUID_DRIFT = 0.12;
    public static final double SQUID_DRIFT_VERTICAL = 0.05;
    /** Recently hurt: vanilla's flee goal handles it, the drift stays out. */
    public static final int SQUID_HURT_YIELD_TICKS = 100;

    /** Whether the drift stays out because the squid was hit by a mob recently (vanilla's flee goal owns it then). */
    public static boolean squidYieldsToFlee(boolean hasAttacker, int ticksSinceHurt) {
        return hasAttacker && ticksSinceHurt >= 0 && ticksSinceHurt < SQUID_HURT_YIELD_TICKS;
    }

    private WaterLogic() {}

    /** Outcome of one pod check. */
    public enum PodStep { STAY, RETURN, ARRIVED, GIVE_UP }

    /**
     * Whether a dolphin starts swimming back to its pod: it has pod mates, is farther than {@link #POD_STRAY} from
     * their centre, the cooldown has run out and it has plenty of air.
     */
    public static boolean podStraggler(int mates, double distanceToCentre, long cooldownLeft, int air) {
        if (mates <= 0 || !(distanceToCentre > POD_STRAY) || !Double.isFinite(distanceToCentre)) return false;
        return cooldownLeft <= 0 && air >= POD_MIN_AIR;
    }

    /** While returning: arrived near the centre, gave up (time out, no path, pod gone) or keep going. */
    public static PodStep podProgress(int mates, double distanceToCentre, long elapsed, boolean pathFailed) {
        if (mates <= 0 || pathFailed || !Double.isFinite(distanceToCentre)) return PodStep.GIVE_UP;
        if (distanceToCentre <= POD_ARRIVED) return PodStep.ARRIVED;
        if (elapsed >= POD_MAX_TICKS) return PodStep.GIVE_UP;
        return PodStep.RETURN;
    }

    /**
     * Small fixed offset (blocks, x and z) from the pod centre for this dolphin, 1.5 to 3 blocks, so returning
     * dolphins do not all aim at the same point.
     */
    public static void podOffset(long seed, double[] out) {
        double angle = Math.floorMod(seed, 360L) * Math.PI / 180.0;
        double radius = 1.5 + Math.floorMod(seed >>> 9, 16L) / 10.0;
        out[0] = Math.cos(angle) * radius;
        out[1] = Math.sin(angle) * radius;
    }

    /** Whether a squid feels threatened by something at this distance. */
    public static boolean squidThreat(boolean predator, double distance, boolean sneaking) {
        if (!(distance >= 0) || !Double.isFinite(distance)) return false;
        if (predator) return distance <= SQUID_PREDATOR;
        return distance <= (sneaking ? SQUID_PLAYER / 2 : SQUID_PLAYER);
    }

    /**
     * Squid drift vector away from a threat, rotated by {@code rotateDegrees} around the vertical axis (the caller
     * tries 0, +60 and -60 when the way straight away is blocked): horizontal length {@link #SQUID_DRIFT}, a gentle
     * vertical part away from the threat. A threat exactly on the squid gives a fixed direction from the seed.
     */
    public static void squidDrift(double px, double py, double pz, double tx, double ty, double tz,
                                  double rotateDegrees, long seed, double[] out) {
        double ax = px - tx, az = pz - tz, ay = py - ty;
        double h = Math.sqrt(ax * ax + az * az);
        if (!(h > 1.0e-6) || !Double.isFinite(h)) {
            double angle = Math.floorMod(seed, 360L) * Math.PI / 180.0;
            ax = Math.cos(angle);
            az = Math.sin(angle);
            h = 1.0;
        }
        ax /= h;
        az /= h;
        double r = Math.toRadians(rotateDegrees);
        double cos = Math.cos(r), sin = Math.sin(r);
        double rx = ax * cos - az * sin, rz = ax * sin + az * cos;
        out[0] = rx * SQUID_DRIFT;
        out[2] = rz * SQUID_DRIFT;
        double vertical = Double.isFinite(ay) ? Math.max(-1.0, Math.min(1.0, ay / 3.0)) : 0.0;
        out[1] = vertical * SQUID_DRIFT_VERTICAL;
    }

    // ---- Drowned -------------------------------------------------------------------------------------------------

    /** Trident drowned: back off when the target comes this close while the trident goal stands and throws ... */
    public static final double DROWNED_BACK_OFF = 4.0;
    /** ... and keep backing off until it is this far again (hysteresis, no wobble at the edge). */
    public static final double DROWNED_BACK_OFF_UNTIL = 6.5;
    /** The vanilla trident goal's attack radius (javap: {@code new DrownedTridentAttackGoal(this, 1.0, 40, 10.0f)}). */
    public static final double DROWNED_TRIDENT_RANGE = 10.0;
    /** Backwards input on land (vanilla strafe units, as the skeleton bow goal uses). */
    public static final float DROWNED_STRAFE_BACK = -0.5f;
    /** Horizontal push per tick while swimming, where the vanilla swim control ignores strafing (drag 0.9: ~0.11 b/t). */
    public static final double DROWNED_SWIM_NUDGE = 0.012;
    /** Walking speed towards a heard noise (multiple of the movement attribute). */
    public static final double DROWNED_HEAR_SPEED = 0.9;

    /**
     * Whether a drowned without a target takes up a noise. At night any audible noise. By day only while it is in
     * water itself and the noise is in water too, so hearing never pulls it onto land against vanilla's day logic
     * (go to water by day, to the beach at night).
     */
    public static boolean drownedHears(boolean day, boolean inWater, boolean noiseInWater) {
        return !day || (inWater && noiseInWater);
    }

    /**
     * Whether a hearing approach or search point (or the end of its path) may be walked to: at night any, by day only
     * one that is under water, so a drowned following a noise by day never steps onto a sunny shore.
     */
    public static boolean drownedWaypoint(boolean day, boolean pointInWater) {
        return !day || pointInWater;
    }

    /**
     * Trident range keeping. Only while the vanilla trident goal is running and standing (in range, sight, no path):
     * start below {@link #DROWNED_BACK_OFF}, continue until {@link #DROWNED_BACK_OFF_UNTIL}.
     */
    public static boolean drownedBackOff(boolean backing, double distance, boolean standing) {
        if (!standing || !Double.isFinite(distance) || distance < 0) return false;
        return distance < (backing ? DROWNED_BACK_OFF_UNTIL : DROWNED_BACK_OFF);
    }

    /**
     * Horizontal push away from the target while swimming, written into {@code out} as x, z; zero when the target
     * is straight above or below (or a number is not finite).
     */
    public static void drownedNudge(double px, double pz, double tx, double tz, double[] out) {
        double dx = px - tx, dz = pz - tz;
        double h = Math.sqrt(dx * dx + dz * dz);
        if (!Double.isFinite(h) || h < 1.0e-6) {
            out[0] = 0;
            out[1] = 0;
            return;
        }
        out[0] = dx / h * DROWNED_SWIM_NUDGE;
        out[1] = dz / h * DROWNED_SWIM_NUDGE;
    }

    // ---- Guardian ------------------------------------------------------------------------------------------------

    public enum GuardianStep { IDLE, TURN, DRIFT, STOP, LINGER }

    /** A guardian never drifts closer to a noise than this. */
    public static final double GUARDIAN_STANDOFF = 8.0;
    public static final int GUARDIAN_LINGER_TICKS = 60;
    public static final double GUARDIAN_SPEED = 0.7;
    public static final float GUARDIAN_MIN_LOUDNESS = 0.25f;
    /** Share of its velocity a guardian keeps when it reaches the stand-off (it coasts far under water drag). */
    public static final double GUARDIAN_BRAKE = 0.3;

    /** Whether a noise is loud enough at the guardian (walls already counted) to be taken up at all. */
    public static boolean guardianInterested(float loudness) {
        return loudness >= GUARDIAN_MIN_LOUDNESS;
    }

    /**
     * Whether a guardian keeps following a noise: it must be in water itself, the noise must be in water and inside
     * its home restriction (if it has one), so it never leaves the water or its monument for a sound.
     */
    public static boolean guardianMayFollow(boolean inWater, boolean noiseInWater, boolean withinRestriction) {
        return inWater && noiseInWater && withinRestriction;
    }

    /** Step for the hearing phase; STOP means: stop following now and linger, looking at the place. */
    public static GuardianStep guardianStep(MonsterLogic.Hearing.Phase phase, double distanceToNoise, long now,
            long lingerUntil) {
        if (lingerUntil != Long.MIN_VALUE && now < lingerUntil) return GuardianStep.LINGER;
        if (phase == null || phase == MonsterLogic.Hearing.Phase.IDLE) return GuardianStep.IDLE;
        if (phase == MonsterLogic.Hearing.Phase.TURN) return GuardianStep.TURN;
        return !(distanceToNoise > GUARDIAN_STANDOFF) ? GuardianStep.STOP : GuardianStep.DRIFT;
    }
}
