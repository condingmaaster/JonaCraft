package io.github.codingjona.jonacraft.core;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * {@code config/jonacraft/seasons.properties}: {@code enabled} (default true) and {@code days_per_season}
 * (default 8, 1 to 64). Nonsense falls back to the default value of that key and never throws; a missing file is
 * written with the defaults.
 */
public record SeasonsConfig(boolean enabled, int daysPerSeason) {
    public static SeasonsConfig defaults() {
        return new SeasonsConfig(true, Seasons.DEFAULT_DAYS);
    }

    public static SeasonsConfig parse(Properties properties) {
        String enabled = properties.getProperty("enabled", "true").trim();
        boolean on = !enabled.equalsIgnoreCase("false");
        int days = Seasons.DEFAULT_DAYS;
        try {
            days = Seasons.clampDays(Integer.parseInt(properties.getProperty("days_per_season", "8").trim()));
        } catch (NumberFormatException ignored) {
            // keeps the default
        }
        return new SeasonsConfig(on, days);
    }

    public static SeasonsConfig load(Path file) {
        if (!Files.isRegularFile(file)) {
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file, "# Seasons: four seasons of days_per_season game days each (1-64).\n"
                        + "# They shift temperature (survival) and crop growth. enabled=false turns both off.\n"
                        + "enabled=true\ndays_per_season=8\n", StandardCharsets.UTF_8);
            } catch (IOException e) {
                JonaCraftCore.LOGGER.warn("Could not write the default seasons.properties: {}", e.toString());
            }
            return defaults();
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException | IllegalArgumentException e) {
            JonaCraftCore.LOGGER.warn("Could not read seasons.properties ({}); using the defaults", e.toString());
            return defaults();
        }
        return parse(properties);
    }
}
