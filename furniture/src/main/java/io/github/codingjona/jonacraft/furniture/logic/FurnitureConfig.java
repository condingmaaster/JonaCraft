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
public record FurnitureConfig(boolean oilLamp, int shelfItemDistance) {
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
    public static final FurnitureConfig DEFAULTS = new FurnitureConfig(true, UNSET);

    public FurnitureConfig {
        if (shelfItemDistance != UNSET) {
            shelfItemDistance = Math.max(MIN_DISTANCE, Math.min(MAX_DISTANCE, shelfItemDistance));
        }
    }

    public FurnitureConfig(boolean oilLamp) {
        this(oilLamp, UNSET);
    }

    public static FurnitureConfig parse(Properties p) {
        return new FurnitureConfig(bool(p, "oil_lamp.enabled", DEFAULTS.oilLamp),
                distance(p.getProperty(SHELF_ITEM_DISTANCE)));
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
                        : SHELF_ITEM_DISTANCE + "=" + shelfItemDistance) + "\n";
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
