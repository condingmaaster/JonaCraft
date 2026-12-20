package io.github.codingjona.jonacraft.atmosphere.logic;

/**
 * How strong the mountain wind bed should be where the camera is. Inputs are what the client world shows: the
 * camera height, the surface height and top block at 16 ring points around it (8 directions at 12 and at 32
 * blocks), the sky light at the camera and the vanilla rain and thunder levels.
 * <ul>
 * <li>height: height above the mean of the ring ({@link #RELIEF_START} to {@link #RELIEF_FULL} blocks) and
 * absolute altitude ({@link #ALTITUDE_START} to {@link #ALTITUDE_FULL}), combined so either alone can carry it;</li>
 * <li>openness: share of ring points lower than the camera (a ridge is open, a hollow on a high plateau is not);</li>
 * <li>shelter: share of ring points whose top block is leaves (forest) takes up to 75 % away;</li>
 * <li>sky: (sky light / 15)^2, so caves, houses and overhangs silence it;</li>
 * <li>weather: rain and thunder raise it by up to 70 %, thunder adds a little even lower down.</li>
 * </ul>
 * The ring is refreshed by a rolling cursor, {@link #RING_SAMPLES_PER_TICK} points per tick (a full refresh every
 * 8 ticks). Pure Java, fixed arrays.
 */
public final class MountainWind {
    public static final int RING_POINTS = 16;
    public static final int NEAR_RADIUS = 12;
    public static final int FAR_RADIUS = 32;
    public static final int RING_SAMPLES_PER_TICK = 2;
    public static final double RELIEF_START = 2.0;
    public static final double RELIEF_FULL = 24.0;
    public static final double ALTITUDE_START = 100.0;
    public static final double ALTITUDE_FULL = 200.0;
    /** Weight of altitude against relief: a high plateau alone reaches 70 % of the height factor. */
    public static final double ALTITUDE_WEIGHT = 0.7;
    public static final double MIN_OPENNESS_FACTOR = 0.35;
    public static final double MAX_SHELTER = 0.75;
    public static final double RAIN_BOOST = 0.35;
    public static final double THUNDER_BOOST = 0.35;
    public static final double THUNDER_FLOOR = 0.12;
    /** At least this many valid ring points are needed for a judgement; fewer (unloaded chunks) means silence. */
    public static final int MIN_VALID_POINTS = 8;
    /** Smoothing of the played level: one-pole follow per tick; full level from silence in at least 80 ticks, silence in at least 60. */
    public static final double FOLLOW = 0.03;
    public static final double MAX_RISE = 1.0 / 80.0;
    public static final double MAX_FALL = 1.0 / 60.0;

    private static final int[] DIRECTION_X = {1, 1, 0, -1, -1, -1, 0, 1};
    private static final int[] DIRECTION_Z = {0, 1, 1, 1, 0, -1, -1, -1};

    private final int[] height = new int[RING_POINTS];
    private final boolean[] valid = new boolean[RING_POINTS];
    private final boolean[] leafy = new boolean[RING_POINTS];
    private int cursor;

    /** X offset of ring point {@code i} (0-7 near ring, 8-15 far ring; diagonals scaled to the same radius). */
    public static int ringDx(int i) {
        return offset(DIRECTION_X[i % 8], DIRECTION_Z[i % 8], i < 8 ? NEAR_RADIUS : FAR_RADIUS);
    }

    public static int ringDz(int i) {
        return offset(DIRECTION_Z[i % 8], DIRECTION_X[i % 8], i < 8 ? NEAR_RADIUS : FAR_RADIUS);
    }

    private static int offset(int along, int across, int radius) {
        double scale = across != 0 && along != 0 ? Math.sqrt(0.5) : 1.0;
        return (int) Math.round(along * radius * scale);
    }

    /** Index of the next ring point to refresh. */
    public int nextRingPoint() {
        int i = cursor;
        cursor = (cursor + 1) % RING_POINTS;
        return i;
    }

    /** Surface height (heightmap value, first free block) and whether the top block is leaves. */
    public void record(int i, int surface, boolean leaves) {
        height[i] = surface;
        leafy[i] = leaves;
        valid[i] = true;
    }

    /** The point could not be read (chunk not loaded). */
    public void invalidate(int i) {
        valid[i] = false;
    }

    public void reset() {
        for (int i = 0; i < RING_POINTS; i++) valid[i] = false;
        cursor = 0;
    }

    public int validCount() {
        int count = 0;
        for (boolean v : valid) if (v) count++;
        return count;
    }

    /** Target level 0..1 for the camera at {@code cameraY} from the current ring. */
    public double target(double cameraY, int skyLight, float rain, float thunder, boolean submerged) {
        int count = 0;
        double sum = 0.0;
        int lower = 0;
        int leaves = 0;
        for (int i = 0; i < RING_POINTS; i++) {
            if (!valid[i]) continue;
            count++;
            sum += height[i];
            if (height[i] < cameraY - 1.0) lower++;
            if (leafy[i]) leaves++;
        }
        if (count < MIN_VALID_POINTS) return 0.0;
        return level(cameraY - sum / count, cameraY, lower / (double) count, leaves / (double) count, skyLight,
                rain, thunder, submerged);
    }

    /**
     * The wind curve itself.
     *
     * @param relief   camera height above the mean surrounding surface, blocks (negative in a valley)
     * @param altitude camera y
     * @param openness share of surrounding points below the camera, 0..1
     * @param canopy   share of surrounding points topped by leaves, 0..1
     */
    public static double level(double relief, double altitude, double openness, double canopy, int skyLight,
                               float rain, float thunder, boolean submerged) {
        if (submerged || Double.isNaN(relief) || Double.isNaN(altitude)) return 0.0;
        double reliefFactor = smooth((relief - RELIEF_START) / (RELIEF_FULL - RELIEF_START));
        double altitudeFactor = smooth((altitude - ALTITUDE_START) / (ALTITUDE_FULL - ALTITUDE_START));
        double height = 1.0 - (1.0 - reliefFactor) * (1.0 - ALTITUDE_WEIGHT * altitudeFactor);
        double open = MIN_OPENNESS_FACTOR + (1.0 - MIN_OPENNESS_FACTOR) * clamp01(openness);
        double shelter = 1.0 - MAX_SHELTER * clamp01(canopy);
        double sky = Math.max(0, Math.min(15, skyLight)) / 15.0;
        sky *= sky;
        double r = clamp01(rain);
        double t = clamp01(thunder);
        double value = height * open * shelter * sky;
        value = value * (1.0 + RAIN_BOOST * r + THUNDER_BOOST * t) + THUNDER_FLOOR * t * sky * shelter;
        return clamp01(value);
    }

    /** Smoothstep of a value clamped to 0..1. */
    static double smooth(double t) {
        double c = clamp01(t);
        return c * c * (3.0 - 2.0 * c);
    }

    private static double clamp01(double value) {
        if (Double.isNaN(value)) return 0.0;
        return Math.max(0.0, Math.min(1.0, value));
    }
}
