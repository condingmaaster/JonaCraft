package io.github.codingjona.jonacraft.industry.logic;

/**
 * Power of a wind rotor. Pure arithmetic: the block entity gathers the facts (height, free cells, sky, weather,
 * time) and this decides. Higher is windier: the base is 1 from y 48 and grows by 1 every 32 blocks, so a hill
 * gives a little, a mountain flank enough for a mill and only high ridges the 6 a screw press needs.
 */
public final class WindRule {
    /** Cells of the 5 x 5 plane around the rotor's centre, without the centre itself. */
    public static final int CELLS = 24;
    /** Below this many free cells the blades are too hemmed in to turn. */
    public static final int MIN_FREE = 12;
    public static final int MAX_POWER = 12;
    private static final int BASE_FROM_Y = 48;
    private static final int BLOCKS_PER_STEP = 32;
    /** The gust changes about every 100 seconds. */
    private static final long GUST_TICKS = 2000L;

    private WindRule() {}

    /** Wind before the blades are considered: height, weather and gust, 0 when nothing blows. */
    public static int wind(int y, boolean sky, boolean raining, boolean thundering, long gameTime, long salt) {
        if (!sky || y < BASE_FROM_Y) return 0;
        int base = 1 + Math.floorDiv(y - BASE_FROM_Y, BLOCKS_PER_STEP);
        int weather = thundering ? 2 : raining ? 1 : 0;
        return Math.max(0, Math.min(MAX_POWER, base + weather + gust(gameTime, salt)));
    }

    /** -1, 0 or +1, constant for a stretch of {@link #GUST_TICKS} and different per position salt. */
    public static int gust(long gameTime, long salt) {
        long h = Math.floorDiv(gameTime, GUST_TICKS) * 0x9E3779B97F4A7C15L + salt * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (int) Math.floorMod(h, 3L) - 1;
    }

    /** Power sent into the line: the wind scaled by the free share of the blade plane, 0 if too few cells are free. */
    public static int power(int wind, int freeCells) {
        if (wind <= 0 || freeCells < MIN_FREE) return 0;
        int free = Math.min(CELLS, freeCells);
        int scaled = (wind * free + CELLS / 2) / CELLS;
        return Math.max(1, Math.min(MAX_POWER, scaled));
    }
}
