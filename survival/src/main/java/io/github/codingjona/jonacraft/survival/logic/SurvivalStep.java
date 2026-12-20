package io.github.codingjona.jonacraft.survival.logic;

import io.github.codingjona.jonacraft.survival.logic.DamageFloor.Difficulty;
import io.github.codingjona.jonacraft.survival.logic.TemperatureModel.Zone;

/**
 * The per-player update, run once per sample (every 20 ticks by default). All world facts come in as arguments, so
 * the same code runs for a real player, for the debug fake player and in the self-test.
 */
public final class SurvivalStep {
    private SurvivalStep() {}

    /**
     * Facts about the player for this sample.
     *
     * @param ticks        ticks since the last sample
     * @param difficulty   level difficulty
     * @param health       current health
     * @param exempt       creative, spectator or invulnerable: nothing changes, no effects
     * @param sitting      riding a JonaCraft furniture seat
     * @param nearCampfire a lit campfire is within the heat scan box
     */
    public record Context(int ticks, Difficulty difficulty, float health, boolean exempt, boolean sitting,
            boolean nearCampfire) {}

    /** What the server must do after the sample. */
    public record Result(float thirstDamage, float temperatureDamage, int newHints) {
        public static final Result NONE = new Result(0, 0, 0);
    }

    /** Refreshes the wet timer: {@code exposed} means in water or rained on right now. */
    public static boolean updateWet(PlayerSurvival s, boolean exposed, int ticks) {
        s.wetTicks = exposed ? PlayerSurvival.WET_TICKS : Math.max(0, s.wetTicks - Math.max(0, ticks));
        return s.wetTicks > 0;
    }

    /**
     * One sample. {@code inputs} may be {@code null} when temperature is off or not sampled; then T drifts to 0.
     */
    public static Result sample(PlayerSurvival s, SurvivalConfig cfg, TemperatureModel.Inputs inputs, Context ctx) {
        float exhaustion = s.pendingExhaustion;
        s.pendingExhaustion = 0;
        if (!cfg.enabled() || ctx.exempt()) {
            s.regenBlocked = s.sprintBlocked = s.slowed = s.miningSlowed = false;
            s.thirstDamageTimer = 0;
            s.temperatureDamageTimer = 0;
            return Result.NONE;
        }
        boolean peaceful = ctx.difficulty() == Difficulty.PEACEFUL;
        int ticks = Math.max(0, ctx.ticks());
        int hintsBefore = s.hints;

        // Temperature first: the hot zone multiplies thirst drain.
        if (cfg.temperatureOn() && inputs != null) {
            TemperatureModel.Breakdown b = TemperatureModel.target(inputs, cfg);
            s.lastBreakdown = b;
            s.body = TemperatureModel.step(s.body, b.target(), ticks, inputs.wet(), cfg.temperatureRateHundredths());
        } else {
            s.lastBreakdown = null;
            s.body = TemperatureModel.step(s.body, 0f, ticks, false, cfg.temperatureRateHundredths());
        }
        s.zone = cfg.temperatureOn() ? TemperatureModel.zone(s.body) : Zone.COMFORTABLE;

        boolean regenBlocked = false;
        boolean sprintBlocked = false;
        float thirstDamage = 0;
        if (cfg.thirstOn()) {
            if (peaceful) {
                s.thirst = ThirstRules.clamp(s.thirst + ThirstRules.peacefulRefill(ticks));
            } else {
                s.thirst = ThirstRules.clamp(s.thirst - ThirstRules.drain(ticks, exhaustion,
                        cfg.thirstDrainPercent(), TemperatureModel.heatThirstMultiplier(s.zone)));
                regenBlocked = s.thirst <= ThirstRules.THIRSTY;
                sprintBlocked = s.thirst <= ThirstRules.PARCHED;
                hint(s, cfg, Hint.THIRSTY, s.thirst <= ThirstRules.THIRSTY);
                hint(s, cfg, Hint.PARCHED, s.thirst <= ThirstRules.PARCHED);
            }
            if (!peaceful && cfg.damage() && s.thirst <= 0f) {
                hint(s, cfg, Hint.DEHYDRATING, true);
                s.thirstDamageTimer += ticks;
                if (s.thirstDamageTimer >= cfg.thirstDamageInterval()) {
                    s.thirstDamageTimer -= cfg.thirstDamageInterval();
                    if (DamageFloor.allows(ctx.difficulty(), ctx.health(), cfg.canKillOnHard())) {
                        thirstDamage = 1f;
                    }
                }
            } else {
                s.thirstDamageTimer = 0;
            }
        } else {
            s.thirstDamageTimer = 0;
        }

        boolean slowed = false;
        float temperatureDamage = 0;
        if (cfg.temperatureOn() && !peaceful) {
            Zone z = s.zone;
            if (z.hot() && z.severity() >= 2) {
                regenBlocked = true;
            }
            if (z.cold() && z.severity() >= 2) {
                slowed = true;
            }
            hint(s, cfg, Hint.COLD, z.cold());
            hint(s, cfg, Hint.VERY_COLD, z.cold() && z.severity() >= 2);
            hint(s, cfg, Hint.HOT, z.hot());
            hint(s, cfg, Hint.VERY_HOT, z.hot() && z.severity() >= 2 && cfg.regenBlockOn());
            if (cfg.damage() && z.severity() >= 3) {
                hint(s, cfg, z.cold() ? Hint.FREEZING : Hint.OVERHEATING, true);
                s.temperatureDamageTimer += ticks;
                if (s.temperatureDamageTimer >= cfg.temperatureDamageInterval()) {
                    s.temperatureDamageTimer -= cfg.temperatureDamageInterval();
                    if (DamageFloor.allows(ctx.difficulty(), ctx.health() - thirstDamage, cfg.canKillOnHard())) {
                        temperatureDamage = 1f;
                    }
                }
            } else {
                s.temperatureDamageTimer = 0;
            }
        } else {
            s.temperatureDamageTimer = 0;
        }

        boolean miningSlowed = false;
        if (cfg.restOn()) {
            if (peaceful) {
                // Paused like vanilla hunger: no build-up, resting still helps.
                s.tiredness = ctx.sitting() ? Tiredness.step(s.tiredness, ticks, 0, true, ctx.nearCampfire(),
                        cfg.awakeTicksPerPoint()) : s.tiredness;
            } else {
                s.tiredness = Tiredness.step(s.tiredness, ticks, exhaustion, ctx.sitting(), ctx.nearCampfire(),
                        cfg.awakeTicksPerPoint());
                miningSlowed = s.tiredness >= Tiredness.EXHAUSTED;
                hint(s, cfg, Hint.TIRED, s.tiredness >= Tiredness.TIRED);
            }
        }

        s.regenBlocked = regenBlocked && cfg.regenBlockOn();
        s.sprintBlocked = sprintBlocked;
        s.slowed = slowed;
        s.miningSlowed = miningSlowed;
        return new Result(thirstDamage, temperatureDamage, s.hints & ~hintsBefore);
    }

    private static void hint(PlayerSurvival s, SurvivalConfig cfg, Hint hint, boolean condition) {
        if (condition && cfg.hints()) {
            s.hints |= hint.bit();
        }
    }

    /** Extra food exhaustion while cold (fraction of the vanilla amount). */
    public static float coldExhaustionBonus(PlayerSurvival s, SurvivalConfig cfg, boolean peaceful) {
        return cfg.temperatureOn() && !peaceful && s.zone.cold() ? 0.25f : 0f;
    }

    /**
     * Survival's own share of the combat stamina regeneration never goes below this, and of the stamina maximum never
     * below {@link #STAMINA_MAX_FLOOR} (combat clamps the same way; stating it here keeps the promise independent of
     * combat). Combat's own factors (sprint, shield, low food) multiply on top and are not survival's to limit.
     */
    public static final float STAMINA_REGEN_FLOOR = 0.5f;
    public static final float STAMINA_MAX_FLOOR = 0.6f;

    /**
     * Sprinting is stopped on the server too: thirst forbids it and the player is neither riding nor able to fly
     * (the same exceptions as the client's prediction).
     */
    public static boolean mustStopSprint(PlayerSurvival s, SurvivalConfig cfg, boolean passenger, boolean mayFly) {
        return cfg.thirstOn() && s.sprintBlocked && !passenger && !mayFly;
    }

    /** Combat stamina regeneration factor offered through Core (1 = no change). */
    public static float staminaRegenFactor(PlayerSurvival s, SurvivalConfig cfg, boolean peaceful) {
        if (!cfg.enabled() || !cfg.staminaBridge() || peaceful) {
            return 1f;
        }
        float f = 1f;
        if (cfg.thirstOn() && s.thirst <= ThirstRules.THIRSTY) {
            f *= 0.5f;
        }
        if (cfg.temperatureOn() && s.zone.cold()) {
            f *= 0.8f;
        }
        if (cfg.restOn()) {
            f *= Tiredness.regenFactor(s.tiredness);
        }
        return Math.max(STAMINA_REGEN_FLOOR, f);
    }

    /** Combat stamina maximum factor offered through Core (1 = no change). */
    public static float staminaMaxFactor(PlayerSurvival s, SurvivalConfig cfg, boolean peaceful) {
        if (!cfg.enabled() || !cfg.staminaBridge() || peaceful || !cfg.restOn()) {
            return 1f;
        }
        return Math.max(STAMINA_MAX_FLOOR, Tiredness.maxFactor(s.tiredness));
    }
}
