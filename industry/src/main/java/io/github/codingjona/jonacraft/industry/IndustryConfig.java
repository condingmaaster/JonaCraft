package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.core.JonaCraftCore;
import io.github.codingjona.jonacraft.industry.logic.ClientDetail;
import io.github.codingjona.jonacraft.industry.logic.DebrisRule;
import io.github.codingjona.jonacraft.industry.logic.FeatureSwitches;
import io.github.codingjona.jonacraft.industry.logic.RotationNetwork;
import io.github.codingjona.jonacraft.industry.logic.TransportRules;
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
    private static volatile Map<String, String> raw = Map.of();
    private static volatile ClientDetail clientDetail;

    public static DebrisRule.Settings debris() { return debris; }

    /** Which optional machines are switched on (screw press, power gauge). */
    public static FeatureSwitches features() { return features; }

    /**
     * Client draw caps: explicit values from the file, the rest from Core's performance profile. Resolved on first
     * use (renderers are built after every mod's initializer ran, so the profile is known by then).
     */
    public static ClientDetail clientDetail() {
        ClientDetail current = clientDetail;
        if (current == null) {
            current = ClientDetail.resolve(raw, JonaCraftCore.profile());
            clientDetail = current;
        }
        return current;
    }

    private static volatile int beltBypassItems = TransportRules.BYPASS_DEFAULT;

    /** {@code belt.bypass_items} (1-4, default 4): how many items of a belt segment may be handed on out of order. */
    static int beltBypassItems() { return beltBypassItems; }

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
        raw = Map.copyOf(values);
        clientDetail = null;
        features = FeatureSwitches.from(values);
        beltBypassItems = TransportRules.bypassReach(values.get("belt.bypass_items"));
        RotationNetwork.setBeltsPerPower(wholeNumber(values.get("belt.belts_per_power"), RotationNetwork.DEFAULT_BELTS_PER_POWER));
        JonaCraftCore.LOGGER.info("JonaCraft Industry config: belt.belts_per_power={}, debris.accumulation={}, debris.max_layers={}, debris.logs_per_layer={}, "
                        + "press.enabled={}, gauge.enabled={}, chute.enabled={}, belt.enabled={}, belt_carry.enabled={}, reduction_gear.enabled={}, turntable.enabled={}, turntable.rotate_player_view={}",
                RotationNetwork.beltsPerPower(), debris.accumulation(), debris.maxLayers(), debris.logsPerLayer(), features.press(), features.gauge(),
                features.chute(), features.belt(), features.beltCarry(), features.gear(), features.turntable(), features.turntableView());
    }

    /** A whole number from a config value; anything else is the fallback. */
    private static int wholeNumber(String text, int fallback) {
        if (text == null) return fallback;
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException exception) {
            return fallback;
        }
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
                        + "# Belts one power unit pays for: a connected belt line costs 1 power per started n belts (1-64; default 64 = a flat 1 power; 1 = per belt).\n"
                        + "belt.belts_per_power=" + RotationNetwork.DEFAULT_BELTS_PER_POWER + "\n"
                        + "# Items of a belt segment that may be handed on when the front item is refused (1-4; 4 = all, 1 = strict order).\n"
                        + "belt.bypass_items=" + TransportRules.BYPASS_DEFAULT + "\n"
                        + "# Reduction gear: a 2:1 gear for shaft lines, a weak source can start a press behind it (true/false). Off, a placed gear passes rotation straight through.\n"
                        + "reduction_gear.enabled=" + FeatureSwitches.DEFAULTS.gear() + "\n"
                        + "# A running hand mill carries mobs, players and items standing on top of it round its axis, one turn in 4 seconds (true/false).\n"
                        + "turntable.enabled=" + FeatureSwitches.DEFAULTS.turntable() + "\n"
                        + "# The turntable also turns the camera of a player carried (true/false). Off: only the position and the body follow.\n"
                        + "turntable.rotate_player_view=" + FeatureSwitches.DEFAULTS.turntableView() + "\n"
                        + "# Running belts carry mobs and players standing on them, slower than walking (true/false).\n"
                        + "belt_carry.enabled=" + FeatureSwitches.DEFAULTS.beltCarry() + "\n"
                        + "# Client draw caps. Unset, they follow the profile in config/jonacraft/core.properties\n"
                        + "# (docs/design/PERFORMANCE.md); remove the # to fix a value, which then wins over the profile.\n"
                        + "# Any whole number is clamped into its range; blank, auto or other text follows the profile.\n"
                        + "# Blocks up to which items on belts are drawn (8-128; performance 24, otherwise 64).\n"
                        + "#" + ClientDetail.ITEM_DISTANCE + "=64\n"
                        + "# Blocks up to which turning parts are drawn, the water wheel twice as far (8-128;\n"
                        + "# performance 32, balanced 64, ultra 96).\n"
                        + "#" + ClientDetail.PART_DISTANCE + "=64\n"
                        + "# Machine particles only on every n-th tick on average (1-8; performance 2, otherwise 1).\n"
                        + "#" + ClientDetail.PARTICLE_EVERY + "=1\n");
            }
        } catch (Exception exception) {
            JonaCraftCore.LOGGER.warn("JonaCraft Industry: could not write default config {}", path, exception);
        }
    }

    private IndustryConfig() {}
}
