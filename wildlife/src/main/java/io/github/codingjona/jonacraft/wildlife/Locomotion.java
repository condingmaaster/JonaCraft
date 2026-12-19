package io.github.codingjona.jonacraft.wildlife;

/**
 * Pure movement arithmetic shared by every adapter: gaits, speed ramping, arrival, turn limiting, path
 * look-ahead, group vectors, the idle scheduler, simulation tiers and a bounded sway. No Minecraft types; the
 * entity code only applies the results through vanilla navigation, move and look controls.
 */
public final class Locomotion {
    /** Speed factors are multiples of the mob's own movement-speed attribute (the vanilla speed modifier). */
    public enum Gait {
        REST(0.0), WALK(0.8), TROT(1.15), SPRINT(1.6), HOP(0.5), GLIDE(0.9), FLAP(1.3);

        private final double speed;

        Gait(double speed) { this.speed = speed; }

        public double speed() { return speed; }
    }

    /** Distance bands to the nearest player; lower tiers think and steer less often. */
    public enum Tier {
        ACTIVE(10, 1), NEAR(20, 2), FAR(40, 4);

        private final int decisionInterval;
        private final int steeringInterval;

        Tier(int decisionInterval, int steeringInterval) {
            this.decisionInterval = decisionInterval;
            this.steeringInterval = steeringInterval;
        }

        public int decisionInterval() { return decisionInterval; }
        public int steeringInterval() { return steeringInterval; }
    }

    /**
     * How much of the smoothing may apply. OFF is the unmodified vanilla control. COMBAT keeps the speed the
     * running goal asked for (no arrival or turn slow-down) and only rounds turns generously. FULL is for calm
     * movement.
     */
    public enum Smoothing { OFF, COMBAT, FULL }

    public static final float COMBAT_TURN_DEGREES = 60f;

    /**
     * A mob with an attack target that is driven by a vanilla goal (melee chase, bow strafing, wolf combat)
     * must move exactly like vanilla. With a target but under one of our own positioning moves only the
     * harmless part applies. Mounts, riders, leashed, baby and AI-less mobs are never smoothed.
     */
    public static Smoothing smoothing(boolean enabled, boolean hasTarget, boolean ownMove, boolean exempt) {
        if (!enabled || exempt) return Smoothing.OFF;
        if (!hasTarget) return Smoothing.FULL;
        return ownMove ? Smoothing.COMBAT : Smoothing.OFF;
    }

    /**
     * Same as {@link #smoothing(boolean, boolean, boolean, boolean)}, plus: for mobs whose calm movement is
     * driven by vanilla goals that must stay exact (farm animals: panic, tempt, breed, follow parent, eat grass,
     * leads) {@code ownMoveOnly} restricts smoothing to our own moves; whenever a vanilla goal drives, it is OFF.
     */
    public static Smoothing smoothing(boolean enabled, boolean hasTarget, boolean ownMove, boolean exempt,
                                      boolean ownMoveOnly) {
        if (ownMoveOnly && !ownMove) return Smoothing.OFF;
        return smoothing(enabled, hasTarget, ownMove, exempt);
    }

    public enum IdleAct { STAND, LOOK_LEFT, LOOK_RIGHT, LOOK_BACK, SNIFF, SHIFT }

    public static final double ACTIVE_RANGE = 16.0;
    public static final double NEAR_RANGE = 48.0;
    public static final double TIER_HYSTERESIS = 4.0;
    /** Per-tick change of the speed modifier: about one second from standing to a trot. */
    public static final double ACCELERATION = 0.06;
    public static final double BRAKING = 0.12;
    public static final double ARRIVAL_RADIUS = 3.0;
    public static final double MIN_ARRIVAL_FACTOR = 0.45;
    public static final float MAX_TURN_DEGREES = 18f;
    public static final int IDLE_SLOT_TICKS = 60;

    private Locomotion() {}

    /** Gait for a ground animal from its action and urgency (0 calm .. 1 desperate). */
    public static Gait groundGait(WildlifeAction action, float urgency) {
        float u = Needs.unit(urgency);
        return switch (action) {
            case REST -> Gait.REST;
            case FLEE -> u >= 0.35f ? Gait.SPRINT : Gait.TROT;
            case FORAGE, DRINK -> u >= 0.75f ? Gait.TROT : Gait.WALK;
            default -> Gait.WALK;
        };
    }

    /** Gait for a small bird: hops for a step or two, flaps to climb or hurry, otherwise glides. */
    public static Gait birdGait(double distance, double climb, boolean hurried) {
        if (hurried) return Gait.FLAP;
        if (distance < 2.0 && Math.abs(climb) < 0.75) return Gait.HOP;
        return climb > 0.5 ? Gait.FLAP : Gait.GLIDE;
    }

    /** Moves the current speed toward the target by at most one acceleration or braking step; never overshoots. */
    public static double approach(double current, double target, double acceleration, double braking) {
        if (current != current) current = 0.0;
        if (target != target) target = 0.0;
        double up = Math.max(0.0, acceleration), down = Math.max(0.0, braking);
        return target > current ? Math.min(target, current + up) : Math.max(target, current - down);
    }

    /** Cruise speed far away, easing linearly down to a floor inside the arrival radius. */
    public static double arrivalSpeed(double distance, double radius, double cruise, double minFactor) {
        if (!(radius > 0) || distance != distance || distance >= radius) return cruise;
        double floor = Math.max(0.0, Math.min(1.0, minFactor));
        return cruise * (floor + (1.0 - floor) * Math.max(0.0, distance) / radius);
    }

    /** Shortest signed angle from one yaw to another, in -180..180 degrees. */
    public static float angleDifference(float from, float to) {
        float d = (to - from) % 360f;
        if (d >= 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }

    /** Yaw after turning toward the wanted yaw by at most {@code maxStep} degrees. */
    public static float turnToward(float yaw, float wanted, float maxStep) {
        float d = angleDifference(yaw, wanted);
        float step = Math.max(0f, maxStep);
        return yaw + Math.max(-step, Math.min(step, d));
    }

    /** Speed factor for a heading error: full speed when aligned, down to 0.35 when facing 90 degrees off or more. */
    public static double turnSlowdown(float headingErrorDegrees) {
        double e = Math.min(90.0, Math.abs(headingErrorDegrees));
        return 1.0 - 0.65 * (e / 90.0);
    }

    /**
     * Steering target on a path given as node centres: the next node, pulled toward the one after it as the
     * animal closes in, so corners are cut smoothly instead of walking node to node. Returns {x, z}; null when
     * the path has no node left. Blending only happens between nodes on the same level ({@code sameLevel}).
     */
    public static double[] lookAhead(double px, double pz, double[] xs, double[] zs, int next, int count,
                                     double blendDistance, boolean sameLevel) {
        int n = Math.min(count, Math.min(xs.length, zs.length));
        if (next < 0 || next >= n) return null;
        double tx = xs[next], tz = zs[next];
        if (!sameLevel || next + 1 >= n || !(blendDistance > 0)) return new double[] {tx, tz};
        double dx = tx - px, dz = tz - pz;
        double w = 1.0 - Math.min(1.0, Math.sqrt(dx * dx + dz * dz) / blendDistance);
        // At most half way to the following node: the animal never skips the corner cell entirely.
        w *= 0.5;
        return new double[] {tx + (xs[next + 1] - tx) * w, tz + (zs[next + 1] - tz) * w};
    }

    /**
     * Group vector {x, z} for one member: pulled toward the centroid when farther than the cohesion radius,
     * pushed away from members closer than the separation radius. Length is at most 1. Only the first
     * {@link HerdLogic#MAX_NEIGHBOURS} neighbours are used.
     */
    public static double[] groupVector(double px, double pz, double[] xs, double[] zs, int count,
                                       double cohesionRadius, double separationRadius) {
        int n = Math.max(0, Math.min(Math.min(count, HerdLogic.MAX_NEIGHBOURS), Math.min(xs.length, zs.length)));
        double vx = 0, vz = 0;
        if (n == 0) return new double[] {0, 0};
        double[] c = HerdLogic.centroid(xs, zs, n);
        double cx = c[0] - px, cz = c[1] - pz;
        double cd = Math.sqrt(cx * cx + cz * cz);
        if (cohesionRadius > 0 && cd > cohesionRadius) {
            double pull = Math.min(1.0, (cd - cohesionRadius) / cohesionRadius);
            vx += cx / cd * pull;
            vz += cz / cd * pull;
        }
        for (int i = 0; i < n; i++) {
            double dx = px - xs[i], dz = pz - zs[i];
            double d = Math.sqrt(dx * dx + dz * dz);
            if (separationRadius > 0 && d < separationRadius && d > 1.0e-6) {
                double push = (separationRadius - d) / separationRadius;
                vx += dx / d * push;
                vz += dz / d * push;
            }
        }
        double length = Math.sqrt(vx * vx + vz * vz);
        return length > 1.0 ? new double[] {vx / length, vz / length} : new double[] {vx, vz};
    }

    /** Tier for a distance to the nearest player, sticky by the hysteresis margin so borders do not flicker. */
    public static Tier tier(Tier previous, double distance) {
        if (distance != distance) return Tier.FAR;
        Tier prev = previous == null ? Tier.FAR : previous;
        // A closer tier is entered at its nominal range and only left one margin beyond it.
        double activeEdge = ACTIVE_RANGE + (prev == Tier.ACTIVE ? TIER_HYSTERESIS : 0.0);
        double nearEdge = NEAR_RANGE + (prev != Tier.FAR ? TIER_HYSTERESIS : 0.0);
        if (distance <= activeEdge) return Tier.ACTIVE;
        return distance <= nearEdge ? Tier.NEAR : Tier.FAR;
    }

    /**
     * What a calm animal does during one idle slot: one act per individual per slot, mostly standing, never
     * the same glance twice in a row. Deterministic in (seed, slot); no per-tick randomness.
     */
    public static IdleAct idleAct(long seed, long slot) {
        IdleAct act = pick(seed, slot);
        if (act != IdleAct.STAND && act == pick(seed, slot - 1)) return IdleAct.STAND;
        return act;
    }

    public static long idleSlot(long gameTime, int entityId) {
        return Math.floorDiv(gameTime + Math.floorMod(entityId * 13, IDLE_SLOT_TICKS), (long) IDLE_SLOT_TICKS);
    }

    private static IdleAct pick(long seed, long slot) {
        int r = (int) Math.floorMod(mix(seed ^ mix(slot * 0x9E3779B97F4A7C15L)), 20L);
        if (r < 8) return IdleAct.STAND;
        if (r < 11) return IdleAct.LOOK_LEFT;
        if (r < 14) return IdleAct.LOOK_RIGHT;
        if (r < 15) return IdleAct.LOOK_BACK;
        if (r < 18) return IdleAct.SNIFF;
        return IdleAct.SHIFT;
    }

    /**
     * Smooth lateral sway in -amplitude..amplitude: a slow sine with an individual phase and period, so a
     * shuffling walker drifts side to side without any frame-to-frame jitter.
     */
    public static double sway(long seed, long tick, double amplitude) {
        double period = 34.0 + Math.floorMod(mix(seed), 17L);
        double phase = Math.floorMod(mix(seed + 1), 628L) / 100.0;
        return Math.max(0.0, amplitude) * Math.sin(tick * (2.0 * Math.PI / period) + phase);
    }

    // SplitMix64 finalizer.
    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
