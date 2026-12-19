package io.github.codingjona.jonacraft.wildlife;

/**
 * Pure rules for the careful additions to dolphins and squid: when a dolphin that strayed from its pod swims back,
 * and which way a squid drifts away from a threat. No Minecraft types; the entity goals only gather the numbers.
 */
public final class WaterLogic {
    /** Dolphins within this radius count as the pod; the nearest {@link #POD_MEMBERS} define its centre. */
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
}
