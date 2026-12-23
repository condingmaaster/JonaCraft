package io.github.codingjona.jonacraft.core;

/**
 * The year as pure arithmetic: four seasons of {@code daysPerSeason} game days, counted from day 0 of the world
 * (spring starts there). One smooth wave carries both effects, so nothing jumps at a season border: warmest in the
 * middle of summer, coldest in the middle of winter, zero in the middle of spring and autumn.
 */
public final class Seasons {
    public enum Season { SPRING, SUMMER, AUTUMN, WINTER }

    public static final int TICKS_PER_DAY = 24000;
    public static final int MIN_DAYS = 1;
    public static final int MAX_DAYS = 64;
    public static final int DEFAULT_DAYS = 8;
    /** Temperature shift at the height of summer (and its negative in winter), on the biome temperature scale. */
    public static final double TEMPERATURE_AMPLITUDE = 0.3;
    /** Crop growth: 1 + amplitude * wave, so 0.55 in deep winter and 1.45 at midsummer. */
    public static final double GROWTH_AMPLITUDE = 0.45;

    private Seasons() {}

    public static int clampDays(int days) {
        return Math.max(MIN_DAYS, Math.min(MAX_DAYS, days));
    }

    /** Whole days since the world's start (negative day times count as day 0). */
    public static long day(long dayTime) {
        return Math.max(0L, dayTime) / TICKS_PER_DAY;
    }

    public static int yearLength(int daysPerSeason) {
        return 4 * clampDays(daysPerSeason);
    }

    public static Season season(long dayTime, int daysPerSeason) {
        int dps = clampDays(daysPerSeason);
        return Season.values()[(int) (day(dayTime) % yearLength(dps) / dps)];
    }

    /** Day within the current season, starting at 1. */
    public static int dayInSeason(long dayTime, int daysPerSeason) {
        int dps = clampDays(daysPerSeason);
        return (int) (day(dayTime) % yearLength(dps) % dps) + 1;
    }

    /** Position in the year, 0 (first tick of spring) up to but excluding 1; moves smoothly with the time of day. */
    public static double yearFraction(long dayTime, int daysPerSeason) {
        double length = (double) yearLength(daysPerSeason) * TICKS_PER_DAY;
        return (Math.max(0L, dayTime) % (long) length) / length;
    }

    /** +1 at midsummer, -1 at midwinter, 0 at the middle of spring and autumn. */
    public static double wave(double yearFraction) {
        return Math.sin(2.0 * Math.PI * (yearFraction - 0.125));
    }

    public static double temperatureOffset(long dayTime, int daysPerSeason) {
        return TEMPERATURE_AMPLITUDE * wave(yearFraction(dayTime, daysPerSeason));
    }

    public static double growthFactor(long dayTime, int daysPerSeason) {
        return 1.0 + GROWTH_AMPLITUDE * wave(yearFraction(dayTime, daysPerSeason));
    }
}
