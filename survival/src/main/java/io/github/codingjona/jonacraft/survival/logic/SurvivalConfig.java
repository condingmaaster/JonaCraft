package io.github.codingjona.jonacraft.survival.logic;

import io.github.codingjona.jonacraft.survival.logic.HookTable.Mechanic;
import java.util.Properties;

/**
 * Settings of {@code config/jonacraft_survival.properties} (one global file, like every other module). Parsing never
 * throws. Switches are {@code true}/{@code false}; anything else keeps the default. Preset knobs follow the rule of
 * docs/design/PERFORMANCE.md: a whole number is explicit and clamped into the knob's range; a missing key, a blank
 * value, {@code auto} or any other text means "not set" and the preset decides.
 */
public record SurvivalConfig(
        boolean enabled, Preset preset, String presetWarning,
        boolean thirst, boolean temperature, boolean foodVariety, boolean rest, boolean hints,
        boolean damage, boolean canKillOnHard, int thirstDrainPercent, int thirstDamageInterval,
        int murkyHungerTicks,
        int temperatureRateHundredths, int temperatureDamageInterval, boolean altitudeCold, int altitudeStartY,
        int altitudeBlocksPerDegree, boolean overworldOnly,
        int varietyFloorPercent, int varietyStepPercent, int mealMemory, int wellFedSaturation,
        int awakeTicksPerPoint, boolean staminaBridge, int sampleInterval,
        boolean hudThirst, boolean hudTemperature, boolean hudStatus) {

    public static final Preset DEFAULT_PRESET = Preset.GENTLE;
    public static final SurvivalConfig DEFAULTS = parse(new Properties());

    /**
     * Is {@code thirst} on and the module enabled. The three mechanic switches below also read {@link HookStatus}:
     * a mechanic whose mixin hook is missing is off whatever the file says (see {@code HookCheck}).
     */
    public boolean thirstOn() {
        return enabled && thirst && HookStatus.on(Mechanic.THIRST);
    }

    public boolean temperatureOn() {
        return enabled && temperature && HookStatus.on(Mechanic.TEMPERATURE);
    }

    public boolean foodVarietyOn() {
        return enabled && foodVariety && HookStatus.on(Mechanic.FOOD_VARIETY);
    }

    /** Thirst and heat may stop natural healing (needs the {@code FoodData.tick} hook). */
    public boolean regenBlockOn() {
        return HookStatus.on(Mechanic.REGEN_BLOCK);
    }

    public boolean restOn() {
        return enabled && rest;
    }

    public static SurvivalConfig parse(Properties p) {
        String rawPreset = p.getProperty("preset");
        Preset parsed = Preset.byId(rawPreset);
        Preset preset = parsed == null ? DEFAULT_PRESET : parsed;
        String warning = parsed == null && rawPreset != null && !rawPreset.isBlank()
                ? "unknown preset '" + rawPreset.trim() + "', using " + preset.id : null;
        return new SurvivalConfig(
                bool(p, "enabled", true), preset, warning,
                bool(p, "thirst.enabled", true),
                bool(p, "temperature.enabled", true),
                bool(p, "food_variety.enabled", true),
                bool(p, "rest.enabled", true),
                bool(p, "hints.enabled", true),
                bool(p, "damage.enabled", preset.damage),
                bool(p, "damage.can_kill_on_hard", true),
                knob(p, "thirst.drain_percent", preset.drainPercent, 10, 400),
                knob(p, "thirst.damage_interval_ticks", 80, 20, 1200),
                knob(p, "water.murky_hunger_ticks", preset.murkyHungerTicks, 0, 1200),
                knob(p, "temperature.rate_hundredths_per_second", preset.rateHundredths, 1, 100),
                knob(p, "temperature.damage_interval_ticks", 100, 20, 1200),
                bool(p, "temperature.altitude_cold", true),
                knob(p, "temperature.altitude_start_y", 100, -64, 448),
                knob(p, "temperature.altitude_blocks_per_degree", 25, 5, 200),
                bool(p, "temperature.overworld_only", true),
                knob(p, "food_variety.floor_percent", preset.varietyFloorPercent, 10, 100),
                knob(p, "food_variety.step_percent", 20, 0, 50),
                knob(p, "food_variety.memory", 8, 1, 32),
                knob(p, "food_variety.well_fed_saturation", 2, 0, 10),
                knob(p, "rest.awake_ticks_per_point", preset.awakeTicksPerPoint, 100, 24000),
                bool(p, "rest.stamina_bridge", true),
                knob(p, "sample_interval_ticks", 20, 20, 40),
                bool(p, "hud.thirst", true),
                bool(p, "hud.temperature", true),
                bool(p, "hud.status", true));
    }

    /** Default file text. Preset knobs are written as {@code auto} with the three preset values next to them. */
    public static String defaultFileText() {
        StringBuilder b = new StringBuilder();
        b.append("# JonaCraft Survival - thirst, body temperature, food variety, rest. See docs/design/SURVIVAL.md.\n");
        b.append("# Master switch. false = the module does nothing at all (no ticking, no HUD, no effects).\n");
        b.append("enabled=true\n");
        b.append("# Preset: gentle | standard | harsh. It only picks defaults; explicit values below win.\n");
        b.append("preset=").append(DEFAULT_PRESET.id).append('\n');
        b.append("# One switch per mechanic.\n");
        b.append("thirst.enabled=true\ntemperature.enabled=true\nfood_variety.enabled=true\nrest.enabled=true\n");
        b.append("# One-time hints per mechanic and player (chat + action bar).\n");
        b.append("hints.enabled=true\n");
        b.append("# Numbers: a whole number is explicit and clamped into the range; auto (or empty) follows the preset.\n");
        b.append("# Damage at thirst 0 / Freezing / Overheating, only down to the vanilla starvation floor of the\n");
        b.append("# difficulty (Easy 10 HP, Normal 1 HP, Hard may kill). true|false|auto (gentle false, standard/harsh true).\n");
        b.append("damage.enabled=auto\n");
        b.append("# false = Hard stops at 1 HP like Normal.\n");
        b.append("damage.can_kill_on_hard=true\n");
        b.append("# Thirst drain in percent of the base rate (10..400; gentle 50, standard 100, harsh 150).\n");
        b.append("thirst.drain_percent=auto\n");
        b.append("# Ticks between two dehydration hits at thirst 0 (20..1200; 80).\n");
        b.append("thirst.damage_interval_ticks=auto\n");
        b.append("# Hunger effect after murky (swamp) water, ticks (0..1200, 0 = harmless; gentle 100, standard 200, harsh 400).\n");
        b.append("water.murky_hunger_ticks=auto\n");
        b.append("# Body temperature change per second in hundredths of a degree, doubled while wet\n");
        b.append("# (1..100; gentle 8, standard 10, harsh 15).\n");
        b.append("temperature.rate_hundredths_per_second=auto\n");
        b.append("# Ticks between two hits while Freezing/Overheating (20..1200; 100).\n");
        b.append("temperature.damage_interval_ticks=auto\n");
        b.append("# Extra cold above a height: -1 degree per N blocks above the start height.\n");
        b.append("temperature.altitude_cold=true\n");
        b.append("temperature.altitude_start_y=auto\n");
        b.append("temperature.altitude_blocks_per_degree=auto\n");
        b.append("# Temperature only in the Overworld (Nether and End stay vanilla).\n");
        b.append("temperature.overworld_only=true\n");
        b.append("# Food variety: lowest value of a repeated meal in percent (10..100; gentle 70, standard/harsh 40),\n");
        b.append("# loss per repeat in percent (0..50; 20), meals remembered (1..32; 8), Well fed bonus saturation (0..10; 2).\n");
        b.append("food_variety.floor_percent=auto\n");
        b.append("food_variety.step_percent=auto\n");
        b.append("food_variety.memory=auto\n");
        b.append("food_variety.well_fed_saturation=auto\n");
        b.append("# Rest: ticks awake per tiredness point (100..24000; gentle 900, standard 600, harsh 450).\n");
        b.append("rest.awake_ticks_per_point=auto\n");
        b.append("# Offer the stamina modifier (thirst, cold, tiredness) to JonaCraft Combat through Core.\n");
        b.append("rest.stamina_bridge=true\n");
        b.append("# Ticks between two environment samples per player (20..40; 20).\n");
        b.append("sample_interval_ticks=auto\n");
        b.append("# Client only: the plain stand-in HUD line above the hunger bar.\n");
        b.append("hud.thirst=true\nhud.temperature=true\nhud.status=true\n");
        return b.toString();
    }

    /** One line for the log and {@code /jcsurvival config}. */
    public String describe() {
        return "enabled=" + enabled + " preset=" + preset.id + " thirst=" + thirst + " temperature=" + temperature
                + " food_variety=" + foodVariety + " rest=" + rest + " hints=" + hints + " damage=" + damage
                + " kill_on_hard=" + canKillOnHard + " drain=" + thirstDrainPercent + "% murky_hunger="
                + murkyHungerTicks + "t rate=" + temperatureRateHundredths / 100.0 + "/s altitude="
                + (altitudeCold ? "y>" + altitudeStartY + " per " + altitudeBlocksPerDegree : "off")
                + " overworld_only=" + overworldOnly + " variety_floor=" + varietyFloorPercent + "% step="
                + varietyStepPercent + "% memory=" + mealMemory + " awake_ticks_per_point=" + awakeTicksPerPoint
                + " stamina_bridge=" + staminaBridge + " sample=" + sampleInterval + "t";
    }

    static boolean bool(Properties p, String key, boolean fallback) {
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

    /** Whole number: explicit, clamped. Anything else (missing, blank, auto, text): the preset value. */
    static int knob(Properties p, String key, int presetValue, int min, int max) {
        String v = p.getProperty(key);
        if (v == null) {
            return presetValue;
        }
        try {
            long parsed = Long.parseLong(v.trim());
            return (int) Math.max(min, Math.min(max, parsed));
        } catch (NumberFormatException e) {
            return presetValue;
        }
    }
}
