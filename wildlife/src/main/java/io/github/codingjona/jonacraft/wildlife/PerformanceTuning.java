package io.github.codingjona.jonacraft.wildlife;

import java.util.Locale;
import java.util.Properties;

/**
 * Wildlife's share of the performance profile (docs/design/PERFORMANCE.md). The profile itself lives in JonaCraft
 * Core; this module has no compile dependency on Core and reads it as a plain string from Fabric's object share
 * under {@link #SHARE_KEY}. Without Core (or with an unknown value) wildlife keeps its own default, BALANCED.
 *
 * <p>The profile only picks defaults: a value written explicitly into {@code jonacraft_wildlife.properties} always
 * wins. Only knobs whose effect was measured are here; see the numbers table in PERFORMANCE.md.
 */
public final class PerformanceTuning {
    /** Same string as Core's {@code PerformanceProfile.SHARE_KEY}; duplicated on purpose (no compile dependency). */
    public static final String SHARE_KEY = "jonacraft_core:performance_profile";
    /** Ticks between school thinks of a fish near a player (ACTIVE tier); NEAR thinks half as often. */
    public static final String FISH_THINK_TICKS = "performance.fish_think_ticks";
    public static final int MIN_FISH_THINK = 2;
    public static final int MAX_FISH_THINK = 40;

    public enum Profile { PERFORMANCE, BALANCED, ULTRA }

    /** Resolved values for one server session. */
    public record Values(int fishThinkTicks) {
        public Values {
            fishThinkTicks = clamp(fishThinkTicks, MIN_FISH_THINK, MAX_FISH_THINK);
        }
    }

    private PerformanceTuning() {}

    /** Lenient: null, blank or unknown values give BALANCED (this module never fails over Core's config). */
    public static Profile profile(Object shared) {
        if (!(shared instanceof String s)) return Profile.BALANCED;
        return switch (s.trim().toLowerCase(Locale.ROOT)) {
            case "performance", "low" -> Profile.PERFORMANCE;
            case "ultra", "high" -> Profile.ULTRA;
            default -> Profile.BALANCED;
        };
    }

    /** The profile's defaults, before any explicit value. */
    public static Values defaults(Profile profile) {
        Profile p = profile == null ? Profile.BALANCED : profile;
        return switch (p) {
            case PERFORMANCE -> new Values(10);
            case BALANCED -> new Values(5);
            case ULTRA -> new Values(4);
        };
    }

    /** Profile defaults, overridden by every key that is explicitly set to a valid integer. */
    public static Values resolve(Properties properties, Profile profile) {
        Values base = defaults(profile);
        Properties p = properties == null ? new Properties() : properties;
        return new Values(explicit(p.getProperty(FISH_THINK_TICKS), base.fishThinkTicks()));
    }

    /** Whether the key carries an explicit valid value (then the profile does not touch it). */
    public static boolean isExplicit(Properties properties, String key) {
        if (properties == null) return false;
        String value = properties.getProperty(key);
        return value != null && explicit(value, Integer.MIN_VALUE) != Integer.MIN_VALUE;
    }

    private static int explicit(String value, int fallback) {
        if (value == null) return fallback;
        String v = value.trim();
        if (v.isEmpty() || v.equalsIgnoreCase("auto") || v.equalsIgnoreCase("profile")) return fallback;
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
