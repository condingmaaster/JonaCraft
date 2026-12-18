package io.github.codingjona.jonacraft.visuals.logic;

/**
 * Pure decisions of the "hit mobs through plants" pick tweak (docs/design/VISUALS.md). No
 * Minecraft classes: the client hook gathers the facts (tag membership, collision, distances along
 * the view ray) and asks these functions, so every rule is covered by the self-test.
 */
public final class PassThroughRule {
    /** Upper bound of plant cells walked along one view ray (vanilla reach is 3 to 5 blocks). */
    public static final int MAX_PLANTS = 32;
    /** Step past the exit face of a plant cell so the next clip starts in the following cell. */
    public static final double CELL_EPSILON = 1.0e-4;

    private PassThroughRule() {}

    /**
     * Whether the view ray may continue past a block. A block with any collision shape at its
     * position never lets the ray through. Otherwise the shipped tag decides; only when the tag is
     * not available (empty or unknown, e.g. on a dedicated server that does not have this
     * client-only mod's data) the vanilla small-plant fallback decides.
     */
    public static boolean passable(boolean hasCollision, boolean tagAvailable, boolean inTag, boolean fallbackPlant) {
        if (hasCollision) return false;
        return tagAvailable ? inTag : fallbackPlant;
    }

    /**
     * Distance up to which entities are searched behind the plants: the first blocking (non
     * pass-through) hit on the ray, never more than the vanilla entity interaction range.
     * Non-finite or negative inputs give 0 (no search).
     */
    public static double searchDistance(double blockingDistance, double entityRange) {
        if (Double.isNaN(blockingDistance) || Double.isNaN(entityRange) || entityRange <= 0.0) return 0.0;
        if (!Double.isFinite(entityRange)) return 0.0;
        return Math.max(0.0, Math.min(blockingDistance, entityRange));
    }

    /**
     * Whether an entity hit found behind the plants replaces the plant as crosshair target: it has
     * to be in front of the first blocking block and strictly inside the entity range (the same
     * strict {@code closerThan} test vanilla's filterHitResult applies).
     */
    public static boolean acceptEntity(double entityDistance, double blockingDistance, double entityRange) {
        if (!Double.isFinite(entityDistance) || entityDistance < 0.0) return false;
        if (Double.isNaN(blockingDistance) || !Double.isFinite(entityRange) || entityRange <= 0.0) return false;
        return entityDistance < blockingDistance && entityDistance < entityRange;
    }

    /**
     * Ray parameter (distance along the normalised direction {@code d}) at which a ray from
     * {@code e} leaves the unit block cell whose minimum corner is {@code (bx, by, bz)}. Returns
     * {@link Double#POSITIVE_INFINITY} for a zero direction. Used to start the next clip just
     * behind a plant, so no part of a following cell is skipped.
     */
    public static double cellExit(double ex, double ey, double ez, double dx, double dy, double dz, int bx, int by, int bz) {
        double t = Math.min(axisExit(ex, dx, bx), Math.min(axisExit(ey, dy, by), axisExit(ez, dz, bz)));
        return Double.isNaN(t) ? Double.POSITIVE_INFINITY : t;
    }

    private static double axisExit(double origin, double direction, int cell) {
        if (direction > 0.0) return (cell + 1.0 - origin) / direction;
        if (direction < 0.0) return (cell - origin) / direction;
        return Double.POSITIVE_INFINITY;
    }
}
