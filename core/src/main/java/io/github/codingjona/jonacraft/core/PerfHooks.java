package io.github.codingjona.jonacraft.core;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

/**
 * Whether the measuring mixins behind {@code /jonacraft perf} are loaded at all. Decided once at startup, before
 * any Minecraft class exists, by {@link PerfMixinPlugin}: off by default, so normal players (and phones) carry no
 * hook. On with {@code -Djonacraft.perf=true} or {@code diagnostics.hooks=true} in
 * {@code config/jonacraft/core.properties}; the system property, when given, wins over the file.
 *
 * <p>Pure Java (no Minecraft classes): it is used from the mixin plugin.
 */
public final class PerfHooks {
    public static final String PROPERTY = "jonacraft.perf";
    public static final String CONFIG_KEY = "diagnostics.hooks";
    public static final String HOW_TO_ENABLE = "The perf hooks are not loaded. Set " + CONFIG_KEY
            + "=true in config/jonacraft/core.properties (or start Java with -D" + PROPERTY
            + "=true) and restart.";
    private static volatile Boolean decided;

    private PerfHooks() {}

    /** The startup decision: computed once from the system property and the config file, then fixed. */
    public static boolean enabled() {
        Boolean d = decided;
        if (d == null) {
            Path file = null;
            try {
                file = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()
                        .resolve("jonacraft").resolve("core.properties");
            } catch (RuntimeException | LinkageError ignored) {
                // No loader (plain test run): only the system property counts.
            }
            d = requested(System.getProperty(PROPERTY), file);
            decided = d;
        }
        return d;
    }

    /** Pure: the property decides when set; otherwise the file's key; missing or unreadable means off. */
    public static boolean requested(String property, Path coreProperties) {
        if (property != null && !property.isBlank()) return flag(property);
        if (coreProperties == null || !Files.isRegularFile(coreProperties)) return false;
        Properties p = new Properties();
        try (Reader reader = Files.newBufferedReader(coreProperties, StandardCharsets.UTF_8)) {
            p.load(reader);
        } catch (Exception e) {
            return false;
        }
        String value = p.getProperty(CONFIG_KEY);
        return value != null && flag(value);
    }

    private static boolean flag(String value) {
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "true", "on", "yes", "1" -> true;
            default -> false;
        };
    }
}
