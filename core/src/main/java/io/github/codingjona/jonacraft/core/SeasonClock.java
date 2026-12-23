package io.github.codingjona.jonacraft.core;

import net.minecraft.world.level.Level;

/** Reads the season of a level; the one place mixins and other modules ask. Only the Overworld has seasons. */
public final class SeasonClock {
    private static volatile SeasonsConfig config = SeasonsConfig.defaults();

    private SeasonClock() {}

    static void configure(SeasonsConfig loaded) { config = loaded; }

    public static SeasonsConfig config() { return config; }

    public static boolean active(Level level) {
        return config.enabled() && level.dimension() == Level.OVERWORLD;
    }

    public static Seasons.Season season(Level level) {
        return Seasons.season(level.getDayTime(), config.daysPerSeason());
    }

    /** Biome temperature shift, 0 when seasons are off or the level is not the Overworld. */
    public static float temperatureOffset(Level level) {
        return active(level) ? (float) Seasons.temperatureOffset(level.getDayTime(), config.daysPerSeason()) : 0f;
    }

    /** Multiplier for crop growth, 1 when seasons are off or the level is not the Overworld. */
    public static float growthFactor(Level level) {
        return active(level) ? (float) Seasons.growthFactor(level.getDayTime(), config.daysPerSeason()) : 1f;
    }
}
