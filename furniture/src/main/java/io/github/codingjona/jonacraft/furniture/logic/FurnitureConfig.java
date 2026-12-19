package io.github.codingjona.jonacraft.furniture.logic;

import java.util.Properties;

/** Immutable settings of {@code config/jonacraft_furniture.properties}. Parsing never throws; bad values fall back. */
public record FurnitureConfig(boolean oilLamp) {
    public static final String FILE = "jonacraft_furniture.properties";
    public static final FurnitureConfig DEFAULTS = new FurnitureConfig(true);

    public static FurnitureConfig parse(Properties p) {
        return new FurnitureConfig(bool(p, "oil_lamp.enabled", DEFAULTS.oilLamp));
    }

    /** Whether a named feature is on; unknown names count as off (used by the recipe load condition). */
    public boolean enabled(String feature) {
        return "oil_lamp".equals(feature) && oilLamp;
    }

    public String toFileText() {
        return "# JonaCraft Furniture settings\n"
                + "# Oil lamp: can be filled and lit, and its recipe is loaded (true/false). Off, placed lamps go out\n"
                + "# at their next check and stay as decoration; their oil is kept.\n"
                + "oil_lamp.enabled=" + oilLamp + "\n";
    }

    private static boolean bool(Properties p, String key, boolean fallback) {
        String v = p.getProperty(key);
        if (v == null) {
            return fallback;
        }
        v = v.trim();
        if (v.equalsIgnoreCase("true")) {
            return true;
        }
        if (v.equalsIgnoreCase("false")) {
            return false;
        }
        return fallback;
    }
}
