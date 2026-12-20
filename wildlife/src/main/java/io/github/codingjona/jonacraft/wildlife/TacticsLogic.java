package io.github.codingjona.jonacraft.wildlife;

/**
 * Pure combat-tactics arithmetic for the monster adapters. Everything here decides WHERE and WHEN a monster
 * moves (approach angle, stagger delay, back-off, side-step, lurk, spotted); nothing changes how hard it hits,
 * its health, its attack interval, a creeper's fuse or an arrow. Angles use the Minecraft yaw convention in
 * degrees (0 = south/+z, 90 = west/-x); a "relative bearing" is the direction from a target to a monster
 * measured from the direction the target is looking: 0 = straight in front of it, 180 = right behind it.
 */
public final class TacticsLogic {
    private TacticsLogic() {}

    // ---- Shared geometry -----------------------------------------------------------------------------------

    /** Wraps an angle in degrees into (-180, 180]. */
    public static double wrap(double degrees) {
        if (degrees != degrees || Double.isInfinite(degrees)) return 0.0;
        double d = degrees % 360.0;
        if (d <= -180.0) d += 360.0;
        if (d > 180.0) d -= 360.0;
        return d;
    }

    /** Yaw (degrees) of the horizontal direction (dx, dz). */
    public static double yawOf(double dx, double dz) {
        return wrap(Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
    }

    /** Unit vector {x, z} of a yaw in degrees. */
    public static double[] direction(double yawDegrees) {
        double a = Math.toRadians(yawDegrees);
        return new double[] {-Math.sin(a), Math.cos(a)};
    }

    /** Bearing of the point (px, pz) seen from (tx, tz) relative to the yaw the target looks along. */
    public static double relativeBearing(double tx, double tz, double targetYaw, double px, double pz) {
        return wrap(yawOf(px - tx, pz - tz) - targetYaw);
    }

    /** Point {x, z} at {@code radius} from the target in the direction target-yaw + relative angle. */
    public static double[] pointAt(double tx, double tz, double targetYaw, double relative, double radius) {
        double[] d = direction(targetYaw + relative);
        return new double[] {tx + d[0] * radius, tz + d[1] * radius};
    }

    // ---- Zombie group tactics ------------------------------------------------------------------------------

    /** Relative approach angles in the order they are handed out: front, both sides, rear, rear quarters. */
    public static final float[] FLANK_SLOTS = {0f, 90f, -90f, 180f, 135f, -135f};
    /** Radius of the flank ring; a little wider than the plain spread so flankers stay out of reach first. */
    public static final double FLANK_RADIUS = 3.2;
    /**
     * A flanker within this distance of its slot point counts as arrived. Vanilla path following ends one block
     * short of a target block (path accuracy 1), so anything tighter than about 1.5 blocks is never reached.
     */
    public static final double SLOT_ARRIVE = 1.6;
    /** Largest angle (degrees) a flanker walks around the target per waypoint while circling. */
    public static final double CIRCLE_STEP = 60.0;
    /** A flanker never cuts through this cone in front of the target while circling to its slot. */
    public static final double FRONT_CONE = 30.0;
    /** Ticks between two attackers of one group stepping in: the front one first, then the next slot, ... */
    public static final int STAGGER_TICKS = 15;
    /** Upper bound of flanking and waiting before a zombie steps in regardless. */
    public static final int FLANK_MAX_TICKS = 100;
    public static final int BACK_OFF_TICKS = 25;
    public static final int BACK_OFF_COOLDOWN_TICKS = 80;
    public static final double BACK_OFF_DISTANCE = 2.5;
    public static final double BACK_OFF_TURN = 50.0;
    /** Health fraction below which a zombie becomes reckless (no back-off, no shield side-step). */
    public static final double RECKLESS_HEALTH = 0.3;
    public static final double SHIELD_FRONT = 70.0;
    public static final double SHIELD_SIDE = 110.0;
    public static final int SHIELD_STEP_TICKS = 40;
    public static final int SHIELD_COOLDOWN_TICKS = 60;
    public static final double ADJACENT = 2.5;

    /** Result of {@link #assignFlankSlots}: relative slot angle and attack order per pursuer. */
    public record Slots(float[] angles, int[] order) {}

    /**
     * Facing-relative slots for the pursuers of one target. The pursuer whose bearing is nearest the target's
     * facing direction gets the front slot and attack order 0; every other pursuer, in order of increasing
     * |bearing|, takes the free slot closest to its own bearing (so nobody crosses over). Deterministic: ties are
     * broken by index, so every member computes the same assignment from the same inputs. At most
     * {@code FLANK_SLOTS.length} slots; further pursuers reuse slots in the same order.
     */
    public static Slots assignFlankSlots(double[] bearings) {
        int n = bearings == null ? 0 : bearings.length;
        float[] angles = new float[n];
        int[] order = new int[n];
        if (n == 0) return new Slots(angles, order);
        Integer[] byFront = new Integer[n];
        for (int i = 0; i < n; i++) byFront[i] = i;
        java.util.Arrays.sort(byFront, (a, b) -> {
            int c = Double.compare(Math.abs(wrap(bearings[a])), Math.abs(wrap(bearings[b])));
            return c != 0 ? c : Integer.compare(a, b);
        });
        int slots = Math.min(n, FLANK_SLOTS.length);
        boolean[] taken = new boolean[slots];
        for (int k = 0; k < n; k++) {
            int i = byFront[k];
            order[i] = k;
            if (k % FLANK_SLOTS.length == 0) {
                java.util.Arrays.fill(taken, false);
                taken[0] = true;
                angles[i] = FLANK_SLOTS[0];
                continue;
            }
            int best = -1;
            double bestDiff = Double.MAX_VALUE;
            for (int s = 1; s < slots; s++) {
                if (taken[s]) continue;
                double diff = Math.abs(wrap(bearings[i] - FLANK_SLOTS[s]));
                if (diff < bestDiff) {
                    bestDiff = diff;
                    best = s;
                }
            }
            if (best < 0) best = 0;
            taken[best] = true;
            angles[i] = FLANK_SLOTS[best];
        }
        return new Slots(angles, order);
    }

    /** Ticks a pursuer with attack order {@code order} waits at its slot before it steps in. */
    public static int staggerDelay(int order) {
        return Math.max(0, Math.min(FLANK_SLOTS.length - 1, order)) * STAGGER_TICKS;
    }

    /**
     * Next relative bearing to walk to while circling from {@code current} to {@code slot}: the slot itself
     * when it is within one step, otherwise one step along the way round that does not cut through the cone in
     * front of the target (a flanker goes round the side or the back, never across the face).
     */
    public static double circleWaypoint(double current, double slot) {
        double c = wrap(current), s = wrap(slot);
        double diff = wrap(s - c);
        if (Math.abs(diff) <= CIRCLE_STEP) return s;
        double sign = Math.signum(diff);
        if (s != 0.0 && crossesFront(c, diff)) sign = -sign;
        return wrap(c + sign * CIRCLE_STEP);
    }

    // Whether walking from c by diff degrees leads into the front cone closer to the face than the start.
    private static boolean crossesFront(double c, double diff) {
        double limit = Math.min(FRONT_CONE, Math.abs(wrap(c)));
        int steps = (int) Math.ceil(Math.abs(diff) / 5.0);
        for (int i = 1; i < steps; i++) {
            if (Math.abs(wrap(c + diff * i / steps)) < limit) return true;
        }
        return false;
    }

    public static boolean reckless(double health, double maxHealth) {
        return maxHealth > 0 && health == health && health / maxHealth < RECKLESS_HEALTH;
    }

    /**
     * Whether a zombie that was just hit by its target backs off: not when reckless, not more than once per
     * cooldown, and never when it is alone and already next to its target (a lone zombie keeps hitting).
     */
    public static boolean backOff(long now, long lastBackOff, boolean alone, double distance, boolean reckless) {
        if (reckless) return false;
        if (alone && distance <= ADJACENT) return false;
        return lastBackOff == Long.MIN_VALUE || now - lastBackOff >= BACK_OFF_COOLDOWN_TICKS;
    }

    /** Relative bearing to back off towards: away and a little round to {@code side} (+1 or -1). */
    public static double backOffBearing(double current, int side) {
        return wrap(current + (side >= 0 ? BACK_OFF_TURN : -BACK_OFF_TURN));
    }

    public enum ShieldReaction { NONE, SIDESTEP, PRESS }

    /**
     * Reaction to a raised shield: a zombie in front of a blocking target goes round to the side when a path
     * there exists, otherwise it keeps pressing. Reckless zombies just press.
     */
    public static ShieldReaction shield(boolean blocking, double bearing, boolean reckless, boolean sidePathExists) {
        if (!blocking || Math.abs(wrap(bearing)) > SHIELD_FRONT) return ShieldReaction.NONE;
        if (reckless || !sidePathExists) return ShieldReaction.PRESS;
        return ShieldReaction.SIDESTEP;
    }

    /** Relative bearing of the side slot a shield side-step aims for: on the side the zombie already leans to. */
    public static double shieldSide(double bearing, long seed) {
        double b = wrap(bearing);
        int side = b > 1.0 ? 1 : b < -1.0 ? -1 : (Math.floorMod(seed, 2L) == 0 ? 1 : -1);
        return side * SHIELD_SIDE;
    }

    // ---- Skeleton tactics ----------------------------------------------------------------------------------

    /** Shots from one spot before the archer shifts to another one. */
    public static final int SHOTS_PER_MOVE = 3;
    /** Number of candidate firing cells sampled per shift (each costs at most five ray tests). */
    public static final int FIRING_CANDIDATES = 8;
    public static final double LOW_HEALTH = 0.35;
    /** A target closer than this that is still closing in makes the archer step behind cover while it reloads. */
    public static final double HIDE_DISTANCE = 8.0;
    /** Blocks the target must have closed in since the last shot to count as aggressive. */
    public static final double APPROACH_RATE = 1.0;
    public static final int HIDE_TICKS = 20;
    public static final int HIDE_COOLDOWN_TICKS = 80;
    public static final int SHIFT_TICKS = 40;

    /** Whether the archer shifts its firing position now. Low health: after every shot while in the open. */
    public static boolean shouldShift(int shotsHere, boolean hitSinceMove, boolean lowHealth, boolean coverHere) {
        if (hitSinceMove) return true;
        if (lowHealth && !coverHere) return shotsHere >= 1;
        return shotsHere >= SHOTS_PER_MOVE;
    }

    /**
     * Offset {forward, side} in blocks of firing candidate {@code index} relative to the archer, where forward
     * points at the target: short lateral steps on both sides, some a little back, never towards the target.
     */
    public static double[] firingOffset(int index) {
        int i = Math.floorMod(index, FIRING_CANDIDATES);
        double side = (i % 2 == 0 ? 1 : -1) * (2 + (i / 2) % 3);
        double forward = i >= 6 ? -2.0 : (i >= 4 ? -1.0 : 0.0);
        return new double[] {forward, side};
    }

    /** World offset {dx, dz} of a {forward, side} offset when the target lies in direction (ux, uz) (unit). */
    public static double[] rotate(double forward, double side, double ux, double uz) {
        return new double[] {ux * forward - uz * side, uz * forward + ux * side};
    }

    /**
     * Score of a firing candidate with line of sight (-1: unusable). Cover (a neighbouring cell out of sight of
     * the target to step behind) is preferred; a badly hurt archer needs cover or, by day, shade and prefers both.
     */
    public static int firingScore(boolean lineOfSight, boolean cover, boolean shade, boolean lowHealth) {
        if (!lineOfSight) return -1;
        if (lowHealth && !cover && !shade) return -1;
        return (cover ? 2 : 0) + (lowHealth && shade ? 1 : 0);
    }

    /** Whether the archer breaks line of sight while reloading: close, still closing in, cover at hand, not too often. */
    public static boolean hide(double distance, double previousDistance, boolean coverNextToMe, long now, long lastHide) {
        if (!coverNextToMe || distance != distance || previousDistance != previousDistance) return false;
        if (lastHide != Long.MIN_VALUE && now - lastHide < HIDE_COOLDOWN_TICKS) return false;
        return distance < HIDE_DISTANCE && previousDistance - distance > APPROACH_RATE;
    }

    // ---- Spider tactics ------------------------------------------------------------------------------------

    /** Wall cells sampled around the target per search (fixed, small). */
    public static final int WALL_SAMPLES = 8;
    public static final double WALL_RING_MIN = 2.5;
    public static final double WALL_RING_MAX = 4.0;
    /** Vanilla LeapAtTargetGoal leaps at 2..4 blocks; the pounce uses the same reach. */
    public static final double POUNCE_REACH = 4.0;
    public static final double LURK_HEIGHT = 0.5;
    public static final int LURK_TICKS = 20;
    public static final int LURK_MAX_TICKS = 40;
    /** The target counts as looking at something inside this half-angle of its facing. */
    public static final double LOOK_CONE = 30.0;
    public static final int WALL_MAX_TICKS = 120;

    public enum SpiderStep { CLIMB, LURK, POUNCE, GIVE_UP }

    /** Offset {dx, dz} of wall candidate {@code index} around the target (two rings, alternating sides). */
    public static double[] wallOffset(int index) {
        int i = Math.floorMod(index, WALL_SAMPLES);
        double radius = i % 2 == 0 ? WALL_RING_MAX : WALL_RING_MIN;
        double angle = Math.toRadians(i * 45.0 + (i % 2) * 22.5);
        return new double[] {Math.cos(angle) * radius, Math.sin(angle) * radius};
    }

    /**
     * What a spider on a wall near its target does: climb until it is above the target's eye line, then lurk
     * while the target is not looking at it (at most {@link #LURK_TICKS}), then pounce. A spider the target is
     * watching pounces at once (no point hiding). Out of reach or after too long on the wall it gives up and
     * vanilla takes over.
     */
    public static SpiderStep spider(double heightAboveEye, double horizontalDistance, boolean targetLooking,
                                    int lurkTicks, int wallTicks) {
        if (wallTicks > WALL_MAX_TICKS || horizontalDistance > POUNCE_REACH + 2.0) return SpiderStep.GIVE_UP;
        if (heightAboveEye < LURK_HEIGHT) return SpiderStep.CLIMB;
        if (horizontalDistance > POUNCE_REACH) return SpiderStep.GIVE_UP;
        if (targetLooking || lurkTicks >= LURK_TICKS) return SpiderStep.POUNCE;
        return SpiderStep.LURK;
    }

    /** Whether a target looking along {@code targetYaw} looks at something at relative bearing {@code bearing}. */
    public static boolean looking(double bearing) {
        return Math.abs(wrap(bearing)) <= LOOK_CONE;
    }

    /**
     * Horizontal leap velocity {x, z} like vanilla LeapAtTargetGoal: 0.4 towards the target plus a fifth of the
     * current motion (the vertical part stays the vanilla 0.4 set by the adapter).
     */
    public static double[] leap(double dx, double dz, double motionX, double motionZ) {
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length * length <= 1.0e-7) return new double[] {motionX, motionZ};
        return new double[] {dx / length * 0.4 + motionX * 0.2, dz / length * 0.4 + motionZ * 0.2};
    }

    // ---- Creeper tactics -----------------------------------------------------------------------------------

    /** Half-angle of the target's field of view for the creeper's sneaking rules. */
    public static final double VIEW_CONE = 60.0;
    /** Looking this straight at the creeper from mid distance means it was spotted. */
    public static final double SPOTTED_CONE = 15.0;
    public static final double SPOT_MIN = 5.0;
    public static final double SPOT_MAX = 16.0;
    /** The creeper hands over to the vanilla goals (melee approach, then swell) at this distance. */
    public static final double CREEPER_HANDOVER = 4.5;
    public static final double SNEAK_SPEED = 0.6;
    public static final double CREEPER_RING = 6.0;
    public static final int CREEPER_RETREAT_TICKS = 40;
    public static final int CREEPER_PAUSE_TICKS = 60;
    public static final int MAX_ABORTS = 3;

    public enum CreeperStep { VANILLA, CIRCLE, SNEAK, CLOSE_IN, ABORT }

    /**
     * One creeper decision. Inside the hand-over distance (or after too many aborts) vanilla runs everything,
     * including the unchanged swell rule. Spotted (looked at straight on from mid distance with a clear line):
     * abort and back off out of sight. Otherwise circle round to the target's back, sneaking slowly while inside
     * its field of view, and close in once behind or beside it.
     */
    public static CreeperStep creeper(double distance, double bearing, boolean lineOfSight, int aborts) {
        if (distance != distance || distance <= CREEPER_HANDOVER || aborts >= MAX_ABORTS) return CreeperStep.VANILLA;
        double b = Math.abs(wrap(bearing));
        if (lineOfSight && b <= SPOTTED_CONE && distance >= SPOT_MIN && distance <= SPOT_MAX) return CreeperStep.ABORT;
        if (b >= 180.0 - VIEW_CONE - 10.0) return CreeperStep.CLOSE_IN;
        return b <= VIEW_CONE ? CreeperStep.SNEAK : CreeperStep.CIRCLE;
    }

    /** Speed factor of the creeper's own approach: slow inside the target's view at medium range. */
    public static double creeperSpeed(double distance, double bearing) {
        return Math.abs(wrap(bearing)) <= VIEW_CONE && distance <= 12.0 ? SNEAK_SPEED : 1.0;
    }

    /** Longest pause any one hook call can impose (2 s). */
    public static final int MAX_HOOK_PAUSE_TICKS = 40;

    public static int clampPause(int ticks) {
        return Math.max(0, Math.min(MAX_HOOK_PAUSE_TICKS, ticks));
    }

    /** A hook pause is active while {@code now < until} ({@code until} 0 = none). */
    public static boolean pauseActive(long now, long until) {
        return until > 0 && now < until;
    }

    /**
     * Whether a goal may start or keep running at {@code now}. A goal that deliberately holds its flags during a
     * pause (the zombie's STAGGERED mode keeps the vanilla melee goal out) passes {@code holdsOnPause}.
     */
    public static boolean mayAct(boolean holdsOnPause, long now, long pausedUntil) {
        return holdsOnPause || !pauseActive(now, pausedUntil);
    }
}
