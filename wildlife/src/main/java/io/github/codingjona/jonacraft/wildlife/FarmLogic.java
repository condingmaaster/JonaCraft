package io.github.codingjona.jonacraft.wildlife;

/**
 * Pure decisions for the calm life of vanilla farm animals (cow, mooshroom, sheep, pig, chicken): which idle act
 * an individual performs in a slot, where it drifts to keep up with its herd, when the herd as a whole shifts,
 * when a sprinting player makes it step aside and where to, and whether a path is acceptable. No Minecraft types.
 *
 * <p>Everything here only ever replaces the aimless vanilla random stroll and look-around. Breeding, tempting,
 * following a parent, panic, leads, riding, eating grass, shearing, milking and egg laying stay vanilla; the
 * adapter yields to them before any of this runs.
 */
public final class FarmLogic {
    /**
     * Per-species tuning. {@code slotTicks}: length of one idle slot; {@code herdRange}: half size of the fixed
     * neighbour box; {@code cohesion}/{@code separation}: group-vector radii; {@code shiftEvery}: on average one
     * herd shift by the leader per that many slots; {@code shiftMin}/{@code shiftMax}: shift length in blocks;
     * {@code graze}/{@code look}/{@code lookPlayer}: idle weights in percent (the rest is a plain pause).
     */
    public enum Species {
        COW(80, 12.0, 6.0, 1.8, 5, 3.0, 5.0, 45, 25, 10),
        SHEEP(70, 12.0, 5.0, 1.6, 5, 3.0, 5.0, 40, 25, 10),
        PIG(60, 12.0, 6.0, 1.6, 4, 3.0, 5.0, 45, 20, 15),
        CHICKEN(30, 8.0, 4.0, 0.9, 6, 2.0, 3.0, 60, 20, 5);

        private final int slotTicks;
        private final double herdRange, cohesion, separation;
        private final int shiftEvery;
        private final double shiftMin, shiftMax;
        private final int graze, look, lookPlayer;

        Species(int slotTicks, double herdRange, double cohesion, double separation, int shiftEvery,
                double shiftMin, double shiftMax, int graze, int look, int lookPlayer) {
            this.slotTicks = slotTicks;
            this.herdRange = herdRange;
            this.cohesion = cohesion;
            this.separation = separation;
            this.shiftEvery = shiftEvery;
            this.shiftMin = shiftMin;
            this.shiftMax = shiftMax;
            this.graze = graze;
            this.look = look;
            this.lookPlayer = lookPlayer;
        }

        public int slotTicks() { return slotTicks; }
        public double herdRange() { return herdRange; }
        public double cohesion() { return cohesion; }
        public double separation() { return separation; }
        public int shiftEvery() { return shiftEvery; }
    }

    /** What a calm animal does in one slot when it does not move. GRAZE = head down (chicken: peck). */
    public enum Act { GRAZE, LOOK_LEFT, LOOK_RIGHT, LOOK_BACK, LOOK_PLAYER, PAUSE }

    /** Our own moves; IDLE = standing with an {@link Act}. */
    public enum Plan { IDLE, DRIFT, SHIFT, STEP_ASIDE, DRINK }

    /** Thirst per tick (a farm animal gets thirsty in about a day and a quarter) and relief while drinking. */
    public static final float THIRST_RATE = 1f / 24000;
    public static final float DRINK_RELIEF = 1f / 80;
    /** Walks to water from this thirst on, drinks until this low (at most {@link #DRINK_TICKS}). */
    public static final float THIRSTY = 0.3f;
    public static final float QUENCHED = 0.05f;
    public static final int DRINK_TICKS = 100;
    /** Water is only searched this close (a pen and its immediate surroundings) and walked to by a short path. */
    public static final int WATER_RADIUS = 12;
    public static final int MAX_DRINK_NODES = 24;

    /** Smallest group-vector length that is worth a walk. */
    public static final double PULL_MIN = 0.05;
    public static final double MAX_DRIFT_STEP = 6.0;
    public static final double SEPARATION_STEP = 1.5;
    /** Our walks are short: a path longer than this many nodes is not worth it for an aimless move. */
    public static final int MAX_PATH_NODES = 16;
    public static final int MAX_STEP_ASIDE_NODES = 6;
    public static final int MAX_RETRY_SLOTS = 8;
    public static final double WARY_RANGE = 5.0;
    /** Blocks per tick the player must close in (a walk is about 0.22, a sprint about 0.28). */
    public static final double WARY_APPROACH = 0.12;
    public static final int WARY_COOLDOWN_TICKS = 60;

    private FarmLogic() {}

    public static long slot(Species species, long gameTime, int entityId) {
        int t = species.slotTicks;
        return Math.floorDiv(gameTime + Math.floorMod(entityId * 13L, (long) t), (long) t);
    }

    /** Idle act for one slot: deterministic in (seed, slot), never the same glance twice in a row. */
    public static Act idleAct(Species species, long seed, long slot) {
        Act act = pick(species, seed, slot);
        boolean glance = act == Act.LOOK_LEFT || act == Act.LOOK_RIGHT || act == Act.LOOK_BACK;
        if (glance && act == pick(species, seed, slot - 1)) return Act.PAUSE;
        return act;
    }

    private static Act pick(Species s, long seed, long slot) {
        int r = (int) Math.floorMod(mix(seed ^ mix(slot * 0x9E3779B97F4A7C15L)), 100L);
        if (r < s.graze) return Act.GRAZE;
        r -= s.graze;
        if (r < s.look) {
            int third = s.look / 3;
            return r < third ? Act.LOOK_LEFT : r < 2 * third ? Act.LOOK_RIGHT : Act.LOOK_BACK;
        }
        r -= s.look;
        return r < s.lookPlayer ? Act.LOOK_PLAYER : Act.PAUSE;
    }

    /**
     * Where a member walks to stay with the herd, or null when it is fine where it is: toward the centroid when
     * it is beyond the cohesion radius (to about half the radius, at most {@link #MAX_DRIFT_STEP}), a short step
     * away when it stands too close to a neighbour. Uses at most {@link HerdLogic#MAX_NEIGHBOURS} neighbours.
     */
    public static double[] driftTarget(double px, double pz, double[] xs, double[] zs, int count, Species species) {
        double[] group = Locomotion.groupVector(px, pz, xs, zs, count, species.cohesion, species.separation);
        double pull = Math.hypot(group[0], group[1]);
        if (!(pull >= PULL_MIN)) return null;
        double[] c = HerdLogic.centroid(xs, zs, count);
        if (c == null) return null;
        double distance = Math.hypot(c[0] - px, c[1] - pz);
        double step = distance > species.cohesion
                ? Math.min(MAX_DRIFT_STEP, Math.max(SEPARATION_STEP, distance - species.cohesion * 0.5))
                : SEPARATION_STEP;
        return new double[] {px + group[0] / pull * step, pz + group[1] / pull * step};
    }

    /** The herd leader is the member with the lowest entity id among itself and its neighbours. */
    public static boolean leader(int selfId, int[] neighbourIds, int count) {
        int n = Math.max(0, Math.min(count, neighbourIds == null ? 0 : neighbourIds.length));
        for (int i = 0; i < n; i++) if (neighbourIds[i] < selfId) return false;
        return true;
    }

    /**
     * Whether the leader moves the herd in this slot: on average once per {@code shiftEvery} slots (a lone
     * animal half as often). Followers never shift on their own; they follow by cohesion.
     */
    public static boolean shiftSlot(Species species, long seed, long slot, boolean alone) {
        long every = (long) species.shiftEvery * (alone ? 2 : 1);
        return Math.floorMod(mix(seed * 31L + slot), every) == 0;
    }

    /** Destination {x, z} of a herd shift: individual direction per slot, {@code shiftMin..shiftMax} blocks. */
    public static double[] shiftTarget(double px, double pz, long seed, long slot, Species species) {
        long h = mix(seed ^ (slot * 0xC2B2AE3D27D4EB4FL));
        double angle = Math.floorMod(h, 3600L) / 3600.0 * 2.0 * Math.PI;
        double length = species.shiftMin + (species.shiftMax - species.shiftMin) * (Math.floorMod(h >>> 20, 100L) / 99.0);
        return new double[] {px + Math.cos(angle) * length, pz + Math.sin(angle) * length};
    }

    /**
     * Mild wariness: a sprinting player closing in fast from close range makes the animal step aside. Never when
     * the player holds this animal's breeding item, never on a lead, never beyond {@link #WARY_RANGE}.
     */
    public static boolean wary(double distance, double approachPerTick, boolean sprinting, boolean holdsFood,
                               boolean leashed) {
        if (!sprinting || holdsFood || leashed) return false;
        if (!(distance >= 0.0) || distance > WARY_RANGE) return false;
        return approachPerTick >= WARY_APPROACH;
    }

    /**
     * Step-aside cells {x, z} in preference order: sideways to the player's line (2.5 blocks plus a little away
     * from the player, then 2 blocks straight sideways), on the preferred side first. Never toward the player.
     */
    public static double[][] stepAsideCandidates(double px, double pz, double threatX, double threatZ, boolean left) {
        double ax = px - threatX, az = pz - threatZ;
        double d = Math.hypot(ax, az);
        if (!(d > 1.0e-6)) {
            ax = 1.0;
            az = 0.0;
        } else {
            ax /= d;
            az /= d;
        }
        double sx = -az, sz = ax;
        double first = left ? 1.0 : -1.0;
        double[][] out = new double[4][];
        int i = 0;
        for (double side : new double[] {first, -first}) {
            out[i++] = new double[] {px + sx * side * 2.5 + ax, pz + sz * side * 2.5 + az};
            out[i++] = new double[] {px + sx * side * 2.0, pz + sz * side * 2.0};
        }
        return out;
    }

    /** A cell test the adapter supplies (standing room and a short complete path). */
    @FunctionalInterface
    public interface CellTest {
        boolean ok(double x, double z);
    }

    /** Index of the first candidate that passes the test, at most {@code maxTests} tests; -1: do nothing. */
    public static int firstFree(double[][] candidates, CellTest test, int maxTests) {
        if (candidates == null || test == null) return -1;
        int n = Math.min(candidates.length, Math.max(0, maxTests));
        for (int i = 0; i < n; i++) {
            if (candidates[i] != null && test.ok(candidates[i][0], candidates[i][1])) return i;
        }
        return -1;
    }

    /**
     * A path for one of our aimless moves is only taken when it exists, really reaches the cell and is short.
     * Anything else (a herd mate on the other side of a fence, a long way round) is given up quietly.
     */
    public static boolean acceptPath(boolean exists, boolean reaches, int nodes, int maxNodes) {
        return exists && reaches && nodes > 0 && nodes <= maxNodes;
    }

    /** Slots to wait after {@code failures} rejected moves in a row: 1, 2, 4, 8, 8, ... (0 after a success). */
    public static int retrySlots(int failures) {
        if (failures <= 0) return 0;
        return Math.min(MAX_RETRY_SLOTS, 1 << Math.min(10, failures - 1));
    }

    /**
     * Thirst after {@code elapsed} ticks, drinking or not. Catch-up after a long unobserved gap is clamped like
     * {@link Needs#update}: never beyond {@link Needs#CATCH_UP_CEILING} by the gap alone, so no animal wakes up
     * desperate (or dies) from a statistical jump. Invalid input is sanitised.
     */
    public static float thirst(float previous, long elapsed, boolean drinking) {
        float before = Needs.unit(previous);
        long t = Math.max(0L, Math.min(elapsed, Needs.MAX_CATCH_UP_TICKS));
        float next = before + t * (drinking ? -DRINK_RELIEF : THIRST_RATE);
        if (elapsed > Needs.MAX_CATCH_UP_TICKS && !drinking) next = Math.min(next, Math.max(before, Needs.CATCH_UP_CEILING));
        return Needs.unit(next);
    }

    // SplitMix64 finalizer.
    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
