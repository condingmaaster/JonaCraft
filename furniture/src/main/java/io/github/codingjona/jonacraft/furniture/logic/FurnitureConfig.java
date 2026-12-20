package io.github.codingjona.jonacraft.furniture.logic;

import java.util.Locale;
import java.util.Properties;

/**
 * Immutable settings of {@code config/jonacraft_furniture.properties}. Parsing never throws; bad values fall back.
 *
 * <p>{@code shelfItemDistance} is the distance in blocks up to which shelf contents are drawn. In the file, as for
 * every module's performance knob, a whole number is explicit and clamped into 8-128 (so 0 or -5 give 8); missing,
 * blank, "auto", "profile" or other text means "not set" and the performance profile (docs/design/PERFORMANCE.md)
 * decides, see {@link #shelfItemDistance(String)}. In the record, {@link #UNSET} (0) stands for "not set".
 */
public record FurnitureConfig(boolean oilLamp, int shelfItemDistance, boolean handheld, ServerLight serverLight,
        int lightLevel) {
    /** {@code handheld.server_light}: whether the server places a light block at a player carrying a lit lamp. */
    public enum ServerLight { AUTO, ON, OFF }

    public static final String HANDHELD = "handheld.enabled";
    public static final String SERVER_LIGHT = "handheld.server_light";
    public static final String LIGHT_LEVEL = "handheld.light_level";
    public static final int MIN_LIGHT_LEVEL = 1;
    public static final int MAX_LIGHT_LEVEL = 15;
    public static final int DEFAULT_LIGHT_LEVEL = 13;
    /** Ticks between two position checks of the carried light: normal, and with the performance profile. */
    public static final int LIGHT_INTERVAL = 10;
    public static final int PERFORMANCE_LIGHT_INTERVAL = 20;
    /** Mod id of the dynamic-light mod that makes the server light unnecessary (and doubled) when present. */
    public static final String DYNAMIC_LIGHTS_MOD = "lambdynlights";
    public static final String FILE = "jonacraft_furniture.properties";
    public static final String SHELF_ITEM_DISTANCE = "render.shelf_item_distance";
    /** Same string as Core's {@code PerformanceProfile.SHARE_KEY}; no compile dependency on Core. */
    public static final String PROFILE_SHARE_KEY = "jonacraft_core:performance_profile";
    public static final int MIN_DISTANCE = 8;
    public static final int MAX_DISTANCE = 128;
    /** Vanilla's block entity render distance; balanced and ultra keep it. */
    public static final int DEFAULT_SHELF_DISTANCE = 64;
    public static final int PERFORMANCE_SHELF_DISTANCE = 24;
    /** Record value for "not set, follow the profile"; never produced from a number in the file. */
    public static final int UNSET = 0;
    public static final FurnitureConfig DEFAULTS = new FurnitureConfig(true, UNSET, true, ServerLight.AUTO,
            DEFAULT_LIGHT_LEVEL);

    public FurnitureConfig {
        if (shelfItemDistance != UNSET) {
            shelfItemDistance = Math.max(MIN_DISTANCE, Math.min(MAX_DISTANCE, shelfItemDistance));
        }
        serverLight = serverLight == null ? ServerLight.AUTO : serverLight;
        lightLevel = Math.max(MIN_LIGHT_LEVEL, Math.min(MAX_LIGHT_LEVEL, lightLevel));
    }

    public FurnitureConfig(boolean oilLamp, int shelfItemDistance) {
        this(oilLamp, shelfItemDistance, true, ServerLight.AUTO, DEFAULT_LIGHT_LEVEL);
    }

    public FurnitureConfig(boolean oilLamp) {
        this(oilLamp, UNSET);
    }

    public static FurnitureConfig parse(Properties p) {
        return new FurnitureConfig(bool(p, "oil_lamp.enabled", DEFAULTS.oilLamp),
                distance(p.getProperty(SHELF_ITEM_DISTANCE)), bool(p, HANDHELD, DEFAULTS.handheld),
                serverLight(p.getProperty(SERVER_LIGHT)), level(p.getProperty(LIGHT_LEVEL)));
    }

    /**
     * Whether the server places the carried light: on, off, or (auto) on unless the dynamic-light mod is loaded in the
     * same JVM. Always off when the handheld lamp is switched off.
     */
    public boolean serverLightActive(boolean dynamicLightsLoaded) {
        if (!handheld || !oilLamp) return false;
        return switch (serverLight) {
            case ON -> true;
            case OFF -> false;
            case AUTO -> !dynamicLightsLoaded;
        };
    }

    /** Ticks between two position checks of the carried light. */
    public static int lightInterval(String profile) {
        String p = profile == null ? "" : profile.trim().toLowerCase(Locale.ROOT);
        return p.equals("performance") || p.equals("low") ? PERFORMANCE_LIGHT_INTERVAL : LIGHT_INTERVAL;
    }

    /**
     * Shelf item draw distance: the explicit value when set, otherwise the profile's default (performance 24,
     * balanced and ultra 64). {@code profile} is the shared string from Core, or null without Core (balanced).
     */
    public int shelfItemDistance(String profile) {
        if (shelfItemDistance != UNSET) return shelfItemDistance;
        String p = profile == null ? "" : profile.trim().toLowerCase(Locale.ROOT);
        return p.equals("performance") || p.equals("low") ? PERFORMANCE_SHELF_DISTANCE : DEFAULT_SHELF_DISTANCE;
    }

    /** Whether a named feature is on; unknown names count as off (used by the recipe load condition). */
    public boolean enabled(String feature) {
        return "oil_lamp".equals(feature) && oilLamp;
    }

    public String toFileText() {
        return "# JonaCraft Furniture settings\n"
                + "# Oil lamp: can be filled and lit, and its recipe is loaded (true/false). Off, placed lamps go out\n"
                + "# at their next check and stay as decoration; their oil is kept.\n"
                + "oil_lamp.enabled=" + oilLamp + "\n"
                + "# Distance in blocks up to which the items on shelves are drawn (" + MIN_DISTANCE + "-" + MAX_DISTANCE
                + "). Unset, it follows the\n"
                + "# profile in config/jonacraft/core.properties (performance " + PERFORMANCE_SHELF_DISTANCE
                + ", otherwise " + DEFAULT_SHELF_DISTANCE + "). A value set here wins.\n"
                + "# Any whole number is clamped into its range; blank, auto or other text follows the profile.\n"
                + (shelfItemDistance == UNSET ? "#" + SHELF_ITEM_DISTANCE + "=" + DEFAULT_SHELF_DISTANCE
                        : SHELF_ITEM_DISTANCE + "=" + shelfItemDistance) + "\n"
                + "# Lamp in the hand: carry a lit oil lamp and use it (right-click into the air with oil, flint and steel\n"
                + "# or an empty hand in the other hand). Off, lamps can only be placed; lit lamp items go out.\n"
                + HANDHELD + "=" + handheld + "\n"
                + "# Light for the player carrying a lit lamp, made by the server (a single invisible light block that\n"
                + "# follows the player). auto = on, except when the mod lambdynlights is loaded (it lights the lamp\n"
                + "# itself); on = always; off = never. Other players see it as real light, mobs spawn less near it.\n"
                + SERVER_LIGHT + "=" + serverLight.name().toLowerCase(Locale.ROOT) + "\n"
                + "# Light level of that block (" + MIN_LIGHT_LEVEL + "-" + MAX_LIGHT_LEVEL + "); needs a world restart\n"
                + "# to take effect (it is part of the block).\n"
                + LIGHT_LEVEL + "=" + lightLevel + "\n";
    }

    private static ServerLight serverLight(String value) {
        if (value != null) {
            String v = value.trim().toLowerCase(Locale.ROOT);
            for (ServerLight s : ServerLight.values()) {
                if (s.name().toLowerCase(Locale.ROOT).equals(v)) return s;
            }
        }
        return DEFAULTS.serverLight;
    }

    private static int level(String value) {
        if (value == null) return DEFAULT_LIGHT_LEVEL;
        try {
            return Math.max(MIN_LIGHT_LEVEL, Math.min(MAX_LIGHT_LEVEL, Integer.parseInt(value.trim())));
        } catch (NumberFormatException e) {
            return DEFAULT_LIGHT_LEVEL;
        }
    }

    /** Same rule as the other modules: a whole number is explicit (clamped to 8-128), anything else is unset. */
    private static int distance(String value) {
        if (value == null) return UNSET;
        String v = value.trim();
        if (v.isEmpty() || v.equalsIgnoreCase("auto") || v.equalsIgnoreCase("profile")) return UNSET;
        try {
            return Math.max(MIN_DISTANCE, Math.min(MAX_DISTANCE, Integer.parseInt(v)));
        } catch (NumberFormatException e) {
            return UNSET;
        }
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
