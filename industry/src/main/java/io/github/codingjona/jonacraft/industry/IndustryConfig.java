package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.core.JonaCraftCore;
import io.github.codingjona.jonacraft.industry.logic.DebrisRule;
import io.github.codingjona.jonacraft.industry.logic.FeatureSwitches;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

/**
 * Plain properties file {@code config/jonacraft_industry.properties}. Missing file: written with the
 * defaults. Unreadable or nonsense values: defaults or clamped values, a warning, never a crash.
 */
public final class IndustryConfig {
    public static final String FILE = "jonacraft_industry.properties";
    private static volatile DebrisRule.Settings debris = DebrisRule.Settings.DEFAULTS;
    private static volatile FeatureSwitches features = FeatureSwitches.DEFAULTS;

    public static DebrisRule.Settings debris() { return debris; }

    /** Which optional machines are switched on (screw press, power gauge). */
    public static FeatureSwitches features() { return features; }

    static void load() {
        Path path;
        try {
            path = FabricLoader.getInstance().getConfigDir().resolve(FILE);
        } catch (RuntimeException exception) {
            JonaCraftCore.LOGGER.warn("JonaCraft Industry: no config directory, using defaults", exception);
            return;
        }
        Properties properties = new Properties();
        try {
            if (Files.isRegularFile(path)) {
                try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                    properties.load(reader);
                }
            } else {
                writeDefaults(path);
            }
        } catch (Exception exception) {
            JonaCraftCore.LOGGER.warn("JonaCraft Industry: could not read {}, using defaults", path, exception);
            properties.clear();
        }
        Map<String, String> values = new HashMap<>();
        for (String key : properties.stringPropertyNames()) values.put(key, properties.getProperty(key));
        debris = DebrisRule.Settings.from(values);
        features = FeatureSwitches.from(values);
        JonaCraftCore.LOGGER.info("JonaCraft Industry config: debris.accumulation={}, debris.max_layers={}, debris.logs_per_layer={}, "
                        + "press.enabled={}, gauge.enabled={}, chute.enabled={}, belt.enabled={}, belt_carry.enabled={}",
                debris.accumulation(), debris.maxLayers(), debris.logsPerLayer(), features.press(), features.gauge(),
                features.chute(), features.belt(), features.beltCarry());
    }

    private static void writeDefaults(Path path) {
        try {
            Files.createDirectories(path.getParent());
            try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                writer.write("# JonaCraft Industry settings\n"
                        + "# Sawdust piles grow around a working saw bench (true/false).\n"
                        + "debris.accumulation=" + DebrisRule.DEFAULT_ACCUMULATION + "\n"
                        + "# Highest pile, in layers of 1/8 block (1-" + DebrisRule.MAX_LAYERS_LIMIT + ").\n"
                        + "debris.max_layers=" + DebrisRule.DEFAULT_MAX_LAYERS + "\n"
                        + "# Sawn logs per new pile layer (1-" + DebrisRule.MAX_LOGS_PER_LAYER + ").\n"
                        + "debris.logs_per_layer=" + DebrisRule.DEFAULT_LOGS_PER_LAYER + "\n"
                        + "# Screw press: presses seeds into seed oil and press cake (true/false).\n"
                        + "press.enabled=" + FeatureSwitches.DEFAULTS.press() + "\n"
                        + "# Power gauge: shows the power of a shaft line (true/false). Off, it still passes rotation on.\n"
                        + "gauge.enabled=" + FeatureSwitches.DEFAULTS.gauge() + "\n"
                        + "# Wooden chute: moves single items downwards from containers or dropped items (true/false).\n"
                        + "chute.enabled=" + FeatureSwitches.DEFAULTS.chute() + "\n"
                        + "# Conveyor belt: shaft-driven horizontal item transport (true/false).\n"
                        + "belt.enabled=" + FeatureSwitches.DEFAULTS.belt() + "\n"
                        + "# Running belts carry mobs and players standing on them, slower than walking (true/false).\n"
                        + "belt_carry.enabled=" + FeatureSwitches.DEFAULTS.beltCarry() + "\n");
            }
        } catch (Exception exception) {
            JonaCraftCore.LOGGER.warn("JonaCraft Industry: could not write default config {}", path, exception);
        }
    }

    private IndustryConfig() {}
}
