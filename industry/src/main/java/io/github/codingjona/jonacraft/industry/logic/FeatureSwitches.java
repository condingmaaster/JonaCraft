package io.github.codingjona.jonacraft.industry.logic;

import java.util.Map;

/**
 * Per-feature on/off switches from the properties file ({@code <feature>.enabled}). Pure Java.
 *
 * <p>A switched-off feature keeps its blocks and items registered, so worlds that contain them still load
 * and nothing is deleted; its crafting recipes are not loaded (load condition
 * {@code jonacraft_industry:feature_enabled}), it is left out of the creative tabs, and placed blocks stay
 * inert: a press does not work and reports {@link MachineStatus#DISABLED}, a gauge shows nothing. A gauge
 * still passes rotation on, so switching it off never cuts a shaft line.
 */
public record FeatureSwitches(boolean press, boolean gauge) {
    public static final FeatureSwitches DEFAULTS = new FeatureSwitches(true, true);

    /** Reads {@code press.enabled} and {@code gauge.enabled}; anything but true/false keeps the default. */
    public static FeatureSwitches from(Map<String, String> values) {
        return new FeatureSwitches(flag(values.get(IndustryIds.FEATURE_PRESS + ".enabled"), DEFAULTS.press),
                flag(values.get(IndustryIds.FEATURE_GAUGE + ".enabled"), DEFAULTS.gauge));
    }

    /** Whether the named feature is on; unknown names are off, so a typo in a recipe never enables anything. */
    public boolean enabled(String feature) {
        if (IndustryIds.FEATURE_PRESS.equals(feature)) return press;
        if (IndustryIds.FEATURE_GAUGE.equals(feature)) return gauge;
        return false;
    }

    private static boolean flag(String text, boolean fallback) {
        if (text == null) return fallback;
        String trimmed = text.trim();
        if (trimmed.equalsIgnoreCase("true")) return true;
        if (trimmed.equalsIgnoreCase("false")) return false;
        return fallback;
    }
}
