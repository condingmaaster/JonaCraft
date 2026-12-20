package io.github.codingjona.jonacraft.voicechat;

import java.util.Locale;
import java.util.Properties;

/** Lenient, clamped config values: anything unreadable falls back to the safe default. */
public record VoiceConfig(boolean enabled, float minRange, float maxRange, boolean ignoreCreative) {
    public static final String ENABLED = "enabled";
    public static final String MIN_RANGE = "min_range";
    public static final String MAX_RANGE = "max_range";
    public static final String IGNORE_CREATIVE = "ignore_creative";
    public static final float DEFAULT_MIN_RANGE = 4f;
    public static final float DEFAULT_MAX_RANGE = 24f;
    public static final float RANGE_FLOOR = 1f;
    /** Equal to the upper bound of the wildlife noise buffer (checked by the self-test). */
    public static final float RANGE_CEILING = 48f;
    public static final VoiceConfig DEFAULTS = new VoiceConfig(true, DEFAULT_MIN_RANGE, DEFAULT_MAX_RANGE, false);

    public VoiceConfig {
        minRange = clampRange(minRange, DEFAULT_MIN_RANGE);
        maxRange = Math.max(minRange, clampRange(maxRange, DEFAULT_MAX_RANGE));
    }

    public static VoiceConfig from(Properties properties) {
        if (properties == null) return DEFAULTS;
        return new VoiceConfig(
                flag(properties.getProperty(ENABLED), true),
                number(properties.getProperty(MIN_RANGE), DEFAULT_MIN_RANGE),
                number(properties.getProperty(MAX_RANGE), DEFAULT_MAX_RANGE),
                flag(properties.getProperty(IGNORE_CREATIVE), false));
    }

    public static boolean flag(String value, boolean fallback) {
        if (value == null) return fallback;
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "true", "on", "yes", "1" -> true;
            case "false", "off", "no", "0" -> false;
            default -> fallback;
        };
    }

    public static float number(String value, float fallback) {
        if (value == null) return fallback;
        try {
            float parsed = Float.parseFloat(value.trim());
            return Float.isFinite(parsed) ? parsed : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static float clampRange(float value, float fallback) {
        if (!Float.isFinite(value)) return fallback;
        return Math.max(RANGE_FLOOR, Math.min(RANGE_CEILING, value));
    }

    public static String defaults() {
        return "# JonaCraft Voice Chat bridge (development prototype)\n"
                + "# Monsters of JonaCraft Wildlife hear players talking through Simple Voice Chat.\n"
                + "# Only a loudness number and the player position are used; no audio is stored.\n"
                + ENABLED + "=true\n"
                + "# Hearing range in blocks for the quietest and the loudest voice (1 to 48).\n"
                + "# Normal speech (about -30 dBFS) gets about 15 blocks and is heard by monsters up to about 13 blocks.\n"
                + MIN_RANGE + "=4\n" + MAX_RANGE + "=24\n"
                + "# false: creative-mode players make voice noise too, so the bridge can be tested in creative\n"
                + "# (monsters walk to the voice and search there; vanilla still never attacks a creative player).\n"
                + "# true: creative-mode players make no voice noise. Spectators never do.\n"
                + IGNORE_CREATIVE + "=false\n";
    }
}
