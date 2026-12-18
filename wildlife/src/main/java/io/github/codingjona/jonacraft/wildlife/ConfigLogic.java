package io.github.codingjona.jonacraft.wildlife;

import java.util.Properties;

/** Lenient switch parsing for the properties config: anything unreadable falls back to the safe default. */
public final class ConfigLogic {
    public static final String MONSTERS = "monsters.enabled";
    public static final String ZOMBIE = "monsters.zombie";
    public static final String SKELETON = "monsters.skeleton";
    public static final String HEARING = "monsters.hearing";
    public static final String ROAM = "monsters.roam";

    private ConfigLogic() {}

    public static boolean flag(String value, boolean fallback) {
        if (value == null) return fallback;
        return switch (value.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "true", "on", "yes", "1" -> true;
            case "false", "off", "no", "0" -> false;
            default -> fallback;
        };
    }

    /** A monster switch is on only when both the master switch and its own switch are on (default: on). */
    public static boolean monster(Properties properties, String key) {
        Properties p = properties == null ? new Properties() : properties;
        return flag(p.getProperty(MONSTERS), true) && flag(p.getProperty(key), true);
    }

    public static String defaults() {
        return "# JonaCraft Wildlife (development prototype)\n"
                + "# Movement/positioning behaviour added to vanilla monsters. Damage, health and drops stay vanilla.\n"
                + MONSTERS + "=true\n" + ZOMBIE + "=true\n" + SKELETON + "=true\n"
                + "# Zombies and skeletons without a target walk to noises they hear (also through walls) and search there.\n"
                + HEARING + "=true\n"
                + "# Zombies without a target roam in legs with pauses, look around and loosely keep together\n"
                + "# (false: vanilla random stroll only).\n"
                + ROAM + "=true\n";
    }
}
