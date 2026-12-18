package io.github.codingjona.jonacraft.visuals.logic;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Immutable, clamped settings of JonaCraft Visuals. Pure Java: no Minecraft classes, so it is
 * covered by the self-test. Parsing never throws; every malformed value falls back to its default.
 */
public record VisualsConfig(
        boolean enabled,
        boolean heldItemsEnabled,
        float heldItemsScale,
        float heldItemsOffsetY,
        Set<String> heldItemIds,
        boolean fireOverlayEnabled,
        float fireOverlayHeight,
        float fireOverlayOpacity,
        boolean fireOverlayHideWithFireResistance,
        boolean passThroughPlantsEnabled) {

    public static final String FILE_NAME = "jonacraft_visuals.properties";

    /** Config file format. Files without it (or with a lower number) are migrated once, see {@link #migrate}. */
    public static final String KEY_FORMAT = "format";
    public static final int FORMAT = 3;
    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_HELD_ENABLED = "held_items.enabled";
    public static final String KEY_HELD_SCALE = "held_items.scale";
    public static final String KEY_HELD_OFFSET_Y = "held_items.offset_y";
    public static final String KEY_HELD_IDS = "held_items.ids";
    public static final String KEY_FIRE_ENABLED = "fire_overlay.enabled";
    public static final String KEY_FIRE_HEIGHT = "fire_overlay.height";
    public static final String KEY_FIRE_OPACITY = "fire_overlay.opacity";
    public static final String KEY_FIRE_HIDE_WITH_RESISTANCE = "fire_overlay.hide_with_fire_resistance";
    public static final String KEY_PASS_THROUGH_PLANTS = "pass_through_plants.enabled";

    public static final float MIN_SCALE = 0.3f;
    public static final float MAX_SCALE = 1.0f;
    public static final float MIN_OFFSET_Y = -0.5f;
    public static final float MAX_OFFSET_Y = 0.25f;
    public static final int MAX_IDS = 64;

    /*
     * Projected first-person geometry (docs/design/VISUALS.md, "On-screen effect"): scale 0.7 +
     * offset -0.12 leaves the idle shield ~31 % of its vanilla screen area with its top edge at
     * ~16 % instead of ~36 % of the screen height; the totem keeps ~40 % (top ~26 % instead of ~69 %).
     */
    public static final float DEFAULT_SCALE = 0.7f;
    public static final float DEFAULT_OFFSET_Y = -0.12f;
    public static final float DEFAULT_FIRE_HEIGHT = 0.33f;
    public static final float DEFAULT_FIRE_OPACITY = 0.6f;
    public static final String DEFAULT_IDS = "minecraft:shield,minecraft:totem_of_undying";

    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    /** Safe defaults, used for every missing or malformed key. */
    public static final VisualsConfig DEFAULTS = new VisualsConfig(
            true, true, DEFAULT_SCALE, DEFAULT_OFFSET_Y, parseIds(DEFAULT_IDS),
            true, DEFAULT_FIRE_HEIGHT, DEFAULT_FIRE_OPACITY, false, true);

    /** Everything vanilla. Also the state before the client entrypoint has loaded the file. */
    public static final VisualsConfig DISABLED = new VisualsConfig(
            false, false, 1.0f, 0.0f, Set.of(), false, 1.0f, 1.0f, false, false);

    public VisualsConfig {
        heldItemsScale = clamp(heldItemsScale, MIN_SCALE, MAX_SCALE, DEFAULT_SCALE);
        heldItemsOffsetY = clamp(heldItemsOffsetY, MIN_OFFSET_Y, MAX_OFFSET_Y, DEFAULT_OFFSET_Y);
        fireOverlayHeight = clamp(fireOverlayHeight, 0.0f, 1.0f, DEFAULT_FIRE_HEIGHT);
        fireOverlayOpacity = clamp(fireOverlayOpacity, 0.0f, 1.0f, DEFAULT_FIRE_OPACITY);
        heldItemIds = heldItemIds == null
                ? Set.of()
                : Collections.unmodifiableSet(new LinkedHashSet<>(heldItemIds));
    }

    /** True when the held-item tweak applies at all (master switch and section switch). */
    public boolean heldItemsActive() {
        return enabled && heldItemsEnabled && !heldItemIds.isEmpty();
    }

    /** True when the fire overlay tweak applies at all (master switch and section switch). */
    public boolean fireOverlayActive() {
        return enabled && fireOverlayEnabled;
    }

    /** True when attacks may pass through pass-through plants (master switch and section switch). */
    public boolean passThroughPlantsActive() {
        return enabled && passThroughPlantsEnabled;
    }

    /** Parses properties leniently. Null input gives the defaults. Never throws. */
    public static VisualsConfig parse(Properties properties) {
        if (properties == null) return DEFAULTS;
        String ids = properties.getProperty(KEY_HELD_IDS);
        return new VisualsConfig(
                bool(properties.getProperty(KEY_ENABLED), DEFAULTS.enabled),
                bool(properties.getProperty(KEY_HELD_ENABLED), DEFAULTS.heldItemsEnabled),
                number(properties.getProperty(KEY_HELD_SCALE), DEFAULT_SCALE),
                number(properties.getProperty(KEY_HELD_OFFSET_Y), DEFAULT_OFFSET_Y),
                ids == null ? DEFAULTS.heldItemIds : parseIds(ids),
                bool(properties.getProperty(KEY_FIRE_ENABLED), DEFAULTS.fireOverlayEnabled),
                number(properties.getProperty(KEY_FIRE_HEIGHT), DEFAULT_FIRE_HEIGHT),
                number(properties.getProperty(KEY_FIRE_OPACITY), DEFAULT_FIRE_OPACITY),
                bool(properties.getProperty(KEY_FIRE_HIDE_WITH_RESISTANCE), DEFAULTS.fireOverlayHideWithFireResistance),
                bool(properties.getProperty(KEY_PASS_THROUGH_PLANTS), DEFAULTS.passThroughPlantsEnabled));
    }

    /** Result of {@link #loadReport}: the effective config and whether an old file was upgraded. */
    public record Loaded(VisualsConfig config, boolean migrated) {}

    /** Reads the file once, see {@link #loadReport}. Never throws. */
    public static VisualsConfig load(Path file) {
        return loadReport(file).config();
    }

    /**
     * Reads the file once. A missing file is created with the commented defaults; any I/O or syntax
     * problem yields the defaults. A file of an older format is migrated ({@link #migrate}) and
     * rewritten once with its effective raw values. Never throws.
     */
    public static Loaded loadReport(Path file) {
        if (file == null) return new Loaded(DEFAULTS, false);
        try {
            if (!Files.exists(file)) {
                write(file, defaultFileText());
                return new Loaded(DEFAULTS, false);
            }
            Properties properties = new Properties();
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                properties.load(reader);
            }
            boolean migrated = migrate(properties);
            if (migrated) write(file, fileText(properties));
            return new Loaded(parse(properties), migrated);
        } catch (IOException | RuntimeException e) {
            return new Loaded(DEFAULTS, false);
        }
    }

    /**
     * Upgrades properties of an older format in place. Format 1 to 2 changed no value (the defaults
     * stayed the same); 2 to 3 only added the {@code pass_through_plants.enabled} key, which a file
     * without it gets at its default. Neither touches an existing value: only the {@code format}
     * line is set so the file is rewritten once (with the new key visible). Returns false (and
     * changes nothing) when the properties already are of the current format or newer.
     */
    public static boolean migrate(Properties properties) {
        if (properties == null) return false;
        String format = properties.getProperty(KEY_FORMAT);
        int version = 1;
        if (format != null) {
            try {
                version = Integer.parseInt(format.trim());
            } catch (NumberFormatException e) {
                version = 1;
            }
        }
        if (version >= FORMAT) return false;
        properties.setProperty(KEY_FORMAT, Integer.toString(FORMAT));
        return true;
    }

    private static void write(Path file, String text) {
        try {
            if (file.getParent() != null) Files.createDirectories(file.getParent());
            Files.writeString(file, text, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException ignored) {
            // Read-only config directory: run with the values in memory, do not crash.
        }
    }

    /** Commented default file. Parsing it gives {@link #DEFAULTS} (checked by the self-test). */
    public static String defaultFileText() {
        return fileText(new Properties());
    }

    /**
     * Commented file with the raw values of {@code properties} (defaults for missing keys), so a
     * rewrite keeps hand-edited text exactly. Unknown keys are dropped.
     */
    public static String fileText(Properties properties) {
        Properties p = properties == null ? new Properties() : properties;
        return String.join("\n",
                "# JonaCraft Visuals (client only). Read once at client start.",
                "# Malformed values fall back to the default; numbers are clamped to the stated range.",
                "",
                "# File format, do not edit (older files are upgraded once at client start).",
                KEY_FORMAT + "=" + FORMAT,
                "",
                "# Master switch. false = everything is rendered exactly like vanilla.",
                KEY_ENABLED + "=" + raw(p, KEY_ENABLED, "true"),
                "",
                "# Smaller, lower first-person items (first person only).",
                KEY_HELD_ENABLED + "=" + raw(p, KEY_HELD_ENABLED, "true"),
                "# Size factor " + MIN_SCALE + " .. " + MAX_SCALE + " (1.0 = vanilla size). Half of the reduction applies while blocking.",
                KEY_HELD_SCALE + "=" + raw(p, KEY_HELD_SCALE, Float.toString(DEFAULT_SCALE)),
                "# Vertical shift " + MIN_OFFSET_Y + " .. " + MAX_OFFSET_Y + " (negative = lower, 0 = vanilla). Half applies while blocking.",
                KEY_HELD_OFFSET_Y + "=" + raw(p, KEY_HELD_OFFSET_Y, Float.toString(DEFAULT_OFFSET_Y)),
                "# Comma separated item ids. Empty = no item is changed.",
                KEY_HELD_IDS + "=" + raw(p, KEY_HELD_IDS, DEFAULT_IDS),
                "",
                "# Lower, more transparent on-fire screen overlay.",
                KEY_FIRE_ENABLED + "=" + raw(p, KEY_FIRE_ENABLED, "true"),
                "# Approximate share of the screen height the flames may reach, 0 .. 1 (vanilla is about 0.79; 0 hides them).",
                KEY_FIRE_HEIGHT + "=" + raw(p, KEY_FIRE_HEIGHT, Float.toString(DEFAULT_FIRE_HEIGHT)),
                "# Opacity factor 0 .. 1 relative to vanilla (0 hides them).",
                KEY_FIRE_OPACITY + "=" + raw(p, KEY_FIRE_OPACITY, Float.toString(DEFAULT_FIRE_OPACITY)),
                "# With Fire Resistance the overlay is always halved again in height and opacity; true hides it completely.",
                KEY_FIRE_HIDE_WITH_RESISTANCE + "=" + raw(p, KEY_FIRE_HIDE_WITH_RESISTANCE, "false"),
                "",
                "# Attack and use mobs behind tall grass, flowers, saplings and crops (block tag",
                "# jonacraft_visuals:pass_through_plants) instead of breaking the plant. Vanilla reach; never through solid blocks.",
                KEY_PASS_THROUGH_PLANTS + "=" + raw(p, KEY_PASS_THROUGH_PLANTS, "true"),
                "");
    }

    /** Raw value (or fallback) escaped for a properties file line. */
    private static String raw(Properties p, String key, String fallback) {
        String value = p.getProperty(key, fallback);
        StringBuilder out = new StringBuilder(value.length());
        for (char c : value.toCharArray()) {
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    /** Lenient id list: trims, lower-cases, adds the minecraft namespace, drops invalid entries and duplicates. */
    public static Set<String> parseIds(String text) {
        Set<String> ids = new LinkedHashSet<>();
        if (text == null) return ids;
        for (String part : text.split("[,;\\s]+")) {
            String id = part.trim().toLowerCase(Locale.ROOT);
            if (id.isEmpty()) continue;
            if (id.indexOf(':') < 0) id = "minecraft:" + id;
            if (!ID.matcher(id).matches()) continue;
            if (ids.size() >= MAX_IDS) break;
            ids.add(id);
        }
        return ids;
    }

    static boolean bool(String text, boolean fallback) {
        if (text == null) return fallback;
        return switch (text.trim().toLowerCase(Locale.ROOT)) {
            case "true", "yes", "on", "1" -> true;
            case "false", "no", "off", "0" -> false;
            default -> fallback;
        };
    }

    static float number(String text, float fallback) {
        if (text == null) return fallback;
        try {
            float value = Float.parseFloat(text.trim().replace(',', '.'));
            return Float.isFinite(value) ? value : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    static float clamp(float value, float min, float max, float fallback) {
        if (!Float.isFinite(value)) return fallback;
        return Math.max(min, Math.min(max, value));
    }
}
