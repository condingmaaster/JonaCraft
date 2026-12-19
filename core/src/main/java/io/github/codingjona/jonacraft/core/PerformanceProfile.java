package io.github.codingjona.jonacraft.core;

import java.util.Locale;

/**
 * One switch that picks the defaults of every module's budgets and caps. A profile never forces a value: an
 * explicit per-feature setting in a module's own config always wins. World generation never reads it, so a seed
 * generates the same world in every profile.
 *
 * <p>Modules read it without a compile dependency on Core through Fabric's object share: key {@link #SHARE_KEY},
 * value the lower-case {@link #id()} as a {@code String}. Without Core the key is absent and each module keeps its
 * own default, which is the {@link #BALANCED} behaviour.
 */
public enum PerformanceProfile {
    /** Weak devices (phones, old laptops): smaller radii, lower rates, tighter caps. */
    PERFORMANCE,
    /** The behaviour every module had before profiles existed. */
    BALANCED,
    /**
     * Strong PCs: wider radii and higher caps. No profile changes gameplay rules (damage, drops, recipes, machine
     * output); only how often and how far away detail is simulated or drawn, e.g. how often fish re-steer.
     */
    ULTRA;

    /** Key in {@code config/jonacraft/core.properties}. */
    public static final String CONFIG_KEY = "profile";
    /** Fabric object-share key under which Core publishes {@link #id()}. */
    public static final String SHARE_KEY = "jonacraft_core:performance_profile";

    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** Strict parse; null or blank means {@link #BALANCED}, anything unknown is rejected. */
    public static PerformanceProfile parse(String value) {
        if (value == null || value.isBlank()) return BALANCED;
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "performance", "low" -> PERFORMANCE;
            case "balanced", "medium", "default" -> BALANCED;
            case "ultra", "high" -> ULTRA;
            default -> throw new IllegalArgumentException("Unknown performance profile: " + value);
        };
    }
}
