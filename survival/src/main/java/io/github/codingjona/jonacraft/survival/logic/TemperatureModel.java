package io.github.codingjona.jonacraft.survival.logic;

import java.util.Locale;

/**
 * Body temperature (docs/design/SURVIVAL.md section 2.2). The world sampler fills {@link Inputs}; this class turns
 * them into an environment target E with every term visible, and moves body temperature T toward E. No Minecraft
 * classes, so every term is covered by the self-test.
 */
public final class TemperatureModel {
    private TemperatureModel() {}

    public static final float LIMIT = 10f;
    /** Strongest heat sources: lit campfire, fire, lava within the scan box. */
    public static final int HEAT_STRONG = 5;
    /** Lit furnace, smoker, blast furnace. */
    public static final int HEAT_WEAK = 2;
    /** A heat source never warms above this (a campfire does not make you overheat). */
    public static final float HEAT_CAP = 2f;

    /**
     * World inputs at the player (or a probed position).
     *
     * @param biomeTemperature vanilla height-adjusted biome temperature at the feet
     * @param y                feet height
     * @param skyVisible       the sky is visible from the head position (no roof)
     * @param night            the level is in its night phase
     * @param rainingOnPlayer  rain is falling on the head position
     * @param heavyWeather     thunderstorm on the player, or snow falling on the player
     * @param wet              in water, or rained on within the last 600 ticks
     * @param inWater          feet or head in water
     * @param heat             strongest heat source nearby: 0, {@link #HEAT_WEAK} or {@link #HEAT_STRONG}
     * @param leatherPieces    worn pieces from {@code #jonacraft_survival:warm_clothing}
     * @param metalPieces      worn pieces from {@code #jonacraft_survival:hot_clothing}
     * @param fireResistance   the player has Fire Resistance
     * @param activeDimension  temperature applies here (Overworld only by default)
     */
    public record Inputs(float biomeTemperature, int y, boolean skyVisible, boolean night, boolean rainingOnPlayer,
            boolean heavyWeather, boolean wet, boolean inWater, int heat, int leatherPieces, int metalPieces,
            boolean fireResistance, boolean activeDimension) {}

    /** Every term of E, in the order they are applied. */
    public record Breakdown(float base, float altitude, float night, float weather, float wet, float clothing,
            float shelter, float heat, float target, boolean fireResistanceCapped, boolean waterCapped,
            boolean inactive) {
        public String describe() {
            if (inactive) {
                return "E=0 (temperature does not apply in this dimension)";
            }
            return String.format(Locale.ROOT,
                    "E=%.2f = base %.2f + altitude %.2f + night %.2f + weather %.2f + wet %.2f + clothing %.2f"
                            + " + shelter %.2f + heat %.2f%s%s",
                    target, base, altitude, night, weather, wet, clothing, shelter, heat,
                    fireResistanceCapped ? " (fire resistance: no warming above 0)" : "",
                    waterCapped ? " (in water: capped at 0)" : "");
        }
    }

    public enum Zone {
        COMFORTABLE(0), COLD(-1), VERY_COLD(-2), FREEZING(-3), HOT(1), VERY_HOT(2), OVERHEATING(3);

        /** Negative = cold side, positive = hot side, magnitude = severity 0..3. */
        public final int level;

        Zone(int level) {
            this.level = level;
        }

        public boolean cold() {
            return level < 0;
        }

        public boolean hot() {
            return level > 0;
        }

        public int severity() {
            return Math.abs(level);
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Zone byLevel(int level) {
            for (Zone z : values()) {
                if (z.level == level) {
                    return z;
                }
            }
            return COMFORTABLE;
        }
    }

    public static Breakdown target(Inputs in, SurvivalConfig cfg) {
        if (!in.activeDimension()) {
            return new Breakdown(0, 0, 0, 0, 0, 0, 0, 0, 0, false, false, true);
        }
        float base = clamp((in.biomeTemperature() - 0.75f) * 8f);
        float altitude = 0f;
        if (cfg.altitudeCold() && in.y() > cfg.altitudeStartY()) {
            altitude = -(in.y() - cfg.altitudeStartY()) / (float) cfg.altitudeBlocksPerDegree();
        }
        float night = in.night() && in.skyVisible() ? -2f : 0f;
        float weather = in.heavyWeather() ? -3f : in.rainingOnPlayer() ? -2f : 0f;
        float wet = in.wet() ? -2f : 0f;
        // The environment is capped at the zone limit before protection, so clothing, a roof or a campfire always
        // help by their full amount (a summit at night with a campfire is very cold, not freezing).
        float raw = clamp(base + altitude + night + weather + wet);
        float clothing = 0f;
        if (raw < 0) {
            clothing = Math.min(Math.max(0, in.leatherPieces()), -raw); // leather never warms above 0
        } else if (raw > 0) {
            clothing = 0.5f * Math.max(0, in.metalPieces()); // metal armour makes heat worse
        }
        float afterClothing = raw + clothing;
        float shelter = in.skyVisible() ? 0f : -afterClothing * 0.5f; // a roof pulls E halfway toward 0
        float afterShelter = afterClothing + shelter;
        float heat = 0f;
        if (afterShelter < 0 && in.heat() > 0) {
            heat = Math.min(in.heat(), HEAT_CAP - afterShelter);
        }
        float target = clamp(afterShelter + heat);
        boolean fireCapped = false;
        if (in.fireResistance() && target > 0) {
            target = 0f;
            fireCapped = true;
        }
        boolean waterCapped = false;
        if (in.inWater() && target > 0) {
            target = 0f;
            waterCapped = true;
        }
        return new Breakdown(base, altitude, night, weather, wet, clothing, shelter, heat, target, fireCapped,
                waterCapped, false);
    }

    /** Whether the heat scan can change E at all (only when it would be cold without it). */
    public static boolean heatMatters(Inputs withoutHeat, SurvivalConfig cfg) {
        Inputs zero = new Inputs(withoutHeat.biomeTemperature(), withoutHeat.y(), withoutHeat.skyVisible(),
                withoutHeat.night(), withoutHeat.rainingOnPlayer(), withoutHeat.heavyWeather(), withoutHeat.wet(),
                withoutHeat.inWater(), 0, withoutHeat.leatherPieces(), withoutHeat.metalPieces(),
                withoutHeat.fireResistance(), withoutHeat.activeDimension());
        return target(zero, cfg).target() < 0f;
    }

    /** Moves T toward E for {@code ticks}; wet doubles the rate. */
    public static float step(float body, float target, int ticks, boolean wet, int rateHundredths) {
        if (!Float.isFinite(body)) {
            body = 0f;
        }
        float rate = rateHundredths / 100f * (wet ? 2f : 1f);
        float delta = rate * Math.max(0, ticks) / 20f;
        float diff = target - body;
        float moved = Math.abs(diff) <= delta ? target : body + Math.signum(diff) * delta;
        return clamp(moved);
    }

    public static Zone zone(float body) {
        float a = Math.abs(body);
        int severity = a >= 9f ? 3 : a >= 7f ? 2 : a >= 4f ? 1 : 0;
        return Zone.byLevel(body < 0 ? -severity : severity);
    }

    /** Thirst drain multiplier of the hot side. */
    public static float heatThirstMultiplier(Zone zone) {
        return switch (zone) {
            case HOT -> 1.5f;
            case VERY_HOT, OVERHEATING -> 2f;
            default -> 1f;
        };
    }

    public static float clamp(float v) {
        if (!Float.isFinite(v)) {
            return 0f;
        }
        return Math.max(-LIMIT, Math.min(LIMIT, v));
    }
}
