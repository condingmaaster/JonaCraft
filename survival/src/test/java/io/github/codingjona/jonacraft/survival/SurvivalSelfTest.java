package io.github.codingjona.jonacraft.survival;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.codingjona.jonacraft.survival.logic.DamageFloor;
import io.github.codingjona.jonacraft.survival.logic.DamageFloor.Difficulty;
import io.github.codingjona.jonacraft.survival.logic.Hint;
import io.github.codingjona.jonacraft.survival.logic.HookStatus;
import io.github.codingjona.jonacraft.survival.logic.HookTable;
import io.github.codingjona.jonacraft.survival.logic.MealMemory;
import io.github.codingjona.jonacraft.survival.logic.MealMemory.Group;
import io.github.codingjona.jonacraft.survival.logic.MealMemory.Meal;
import io.github.codingjona.jonacraft.survival.logic.PlayerSurvival;
import io.github.codingjona.jonacraft.survival.logic.Preset;
import io.github.codingjona.jonacraft.survival.logic.SurvivalConfig;
import io.github.codingjona.jonacraft.survival.logic.SurvivalStep;
import io.github.codingjona.jonacraft.survival.logic.SurvivalStep.Context;
import io.github.codingjona.jonacraft.survival.logic.TemperatureModel;
import io.github.codingjona.jonacraft.survival.logic.TemperatureModel.Inputs;
import io.github.codingjona.jonacraft.survival.logic.TemperatureModel.Zone;
import io.github.codingjona.jonacraft.survival.logic.ThirstRules;
import io.github.codingjona.jonacraft.survival.logic.Tiredness;
import io.github.codingjona.jonacraft.survival.logic.WaterQuality;
import io.github.codingjona.jonacraft.survival.rules.DrinkMap;
import io.github.codingjona.jonacraft.survival.rules.SurvivalData;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import net.minecraft.nbt.CompoundTag;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Self-test of the survival logic, config, persistence codec and shipped resources. Plain main class with a check
 * counter, run by {@code check}; does not start Minecraft. The world side (sampler, hooks) is exercised on a headless
 * server with {@code /jcsurvival debug} instead.
 */
public final class SurvivalSelfTest {
    private static final Path RES = Path.of("src/main/resources");
    private static final Path SRC = Path.of("src/main/java");
    private static int checks;

    public static void main(String[] args) throws IOException {
        config();
        thirst();
        floors();
        step();
        temperature();
        meals();
        rest();
        state();
        stamina();
        drinks();
        hooks();
        sprintAndCauldron();
        resources();
        System.out.println("SurvivalSelfTest passed: " + checks + " checks");
    }

    static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-3;
    }

    static SurvivalConfig cfg(String text) throws IOException {
        Properties p = new Properties();
        p.load(new StringReader(text));
        return SurvivalConfig.parse(p);
    }

    private static void config() throws IOException {
        SurvivalConfig d = SurvivalConfig.DEFAULTS;
        check(d.enabled() && d.preset() == Preset.GENTLE, "default: enabled, gentle");
        check(!d.damage() && d.thirstDrainPercent() == 50 && d.varietyFloorPercent() == 70, "gentle numbers");
        check(d.murkyHungerTicks() == 100 && d.temperatureRateHundredths() == 8 && d.awakeTicksPerPoint() == 900,
                "gentle numbers 2");
        check(d.altitudeCold() && d.altitudeStartY() == 100 && d.altitudeBlocksPerDegree() == 25, "decision 5");
        check(d.overworldOnly() && d.canKillOnHard() && d.staminaBridge(), "decisions 2, 6, 7");
        SurvivalConfig s = cfg("preset=standard");
        check(s.damage() && s.thirstDrainPercent() == 100 && s.varietyFloorPercent() == 40 && s.murkyHungerTicks() == 200,
                "standard numbers");
        SurvivalConfig h = cfg("preset=harsh");
        check(h.thirstDrainPercent() == 150 && h.temperatureRateHundredths() == 15 && h.murkyHungerTicks() == 400
                && h.awakeTicksPerPoint() == 450, "harsh numbers");
        check(cfg("preset=HARD").preset() == Preset.HARSH, "alias hard");
        SurvivalConfig bad = cfg("preset=brutal");
        check(bad.preset() == Preset.GENTLE && bad.presetWarning() != null, "unknown preset warns, default");
        check(cfg("preset=").presetWarning() == null, "blank preset no warning");
        // Explicit whole numbers win and are clamped; auto/text/blank follow the preset.
        check(cfg("preset=harsh\nthirst.drain_percent=70").thirstDrainPercent() == 70, "explicit wins over preset");
        check(cfg("thirst.drain_percent=0").thirstDrainPercent() == 10, "0 clamps to min");
        check(cfg("thirst.drain_percent=-5").thirstDrainPercent() == 10, "-5 clamps to min");
        check(cfg("thirst.drain_percent=99999999999").thirstDrainPercent() == 400, "huge clamps to max");
        check(cfg("preset=standard\nthirst.drain_percent=auto").thirstDrainPercent() == 100, "auto follows preset");
        check(cfg("preset=standard\nthirst.drain_percent=1.5").thirstDrainPercent() == 100, "decimal is text");
        check(cfg("preset=standard\nthirst.drain_percent=").thirstDrainPercent() == 100, "blank follows preset");
        check(cfg("sample_interval_ticks=5").sampleInterval() == 20 && cfg("sample_interval_ticks=99").sampleInterval() == 40,
                "sample interval 20..40");
        check(!cfg("damage.enabled=false\npreset=harsh").damage(), "explicit damage off");
        check(cfg("damage.enabled=true").damage(), "explicit damage on in gentle");
        check(cfg("damage.enabled=maybe\npreset=standard").damage(), "junk follows preset");
        check(cfg("thirst.enabled=nope").thirst(), "junk switch keeps default");
        SurvivalConfig off = cfg("enabled=false");
        check(!off.enabled() && !off.thirstOn() && !off.temperatureOn() && !off.foodVarietyOn() && !off.restOn(),
                "master switch turns every mechanic off");
        check(!cfg("rest.enabled=false").restOn() && cfg("rest.enabled=false").thirstOn(), "per mechanic switch");
        // The default file parses back to the defaults.
        SurvivalConfig round = cfg(SurvivalConfig.defaultFileText());
        check(round.equals(SurvivalConfig.DEFAULTS), "default file round trip: " + round.describe());
        check(cfg(SurvivalConfig.defaultFileText().replace("preset=gentle", "preset=standard")).damage(),
                "default file with standard: damage auto -> on");
    }

    private static void thirst() throws IOException {
        check(ThirstRules.idleTicksFullToEmpty(100) == 48_000, "standard: full to empty idle in 2 game days");
        check(ThirstRules.idleTicksFullToEmpty(50) == 96_000, "gentle: 4 game days");
        check(ThirstRules.idleTicksFullToEmpty(150) == 32_000, "harsh");
        check(near(ThirstRules.drain(2400, 0, 100, 1), 1), "one point per 2400 ticks");
        check(near(ThirstRules.drain(0, 8, 100, 1), 1), "one point per 8 exhaustion");
        check(near(ThirstRules.drain(2400, 0, 100, 1.5f), 1.5), "hot x1.5");
        check(near(ThirstRules.drain(2400, 0, 50, 2f), 1), "gentle very hot");
        check(near(ThirstRules.drain(-5, -3, 100, 0.5f), 0), "no negative drain");
        check(ThirstRules.drinkAmount(WaterQuality.SALTY, 3) == 0, "salt water cannot be drunk");
        check(ThirstRules.drinkAmount(WaterQuality.MURKY, 3) == 3, "murky hydrates");
        check(ThirstRules.FLOWING_WATER > ThirstRules.SOURCE_WATER, "streams are the best wild water");
        check(ThirstRules.clamp(Float.NaN) == 20 && ThirstRules.clamp(-1) == 0 && ThirstRules.clamp(99) == 20, "clamp");
        check(WaterQuality.classify(true, true) == WaterQuality.SALTY && WaterQuality.classify(false, true)
                == WaterQuality.MURKY && WaterQuality.classify(false, false) == WaterQuality.FRESH, "classify");
        // Full simulation through the real step: standard, comfortable, idle.
        SurvivalConfig std = cfg("preset=standard\ntemperature.enabled=false\nrest.enabled=false");
        PlayerSurvival s = new PlayerSurvival();
        int ticks = 0;
        while (s.thirst > 0 && ticks < 200_000) {
            SurvivalStep.sample(s, std, null, ctx(20, Difficulty.NORMAL, 20));
            ticks += 20;
        }
        check(Math.abs(ticks - 48_000) <= 20, "simulated idle drain to 0 takes 48000 ticks, got " + ticks);
    }

    static Context ctx(int ticks, Difficulty d, float health) {
        return new Context(ticks, d, health, false, false, false);
    }

    private static void floors() {
        // Vanilla starvation: health > 10 || HARD || (health > 1 && NORMAL); never in peaceful.
        check(!DamageFloor.allows(Difficulty.PEACEFUL, 20, true), "peaceful never");
        check(DamageFloor.allows(Difficulty.EASY, 10.5f, true) && !DamageFloor.allows(Difficulty.EASY, 10, true), "easy floor 10");
        check(DamageFloor.allows(Difficulty.NORMAL, 1.5f, true) && !DamageFloor.allows(Difficulty.NORMAL, 1, true), "normal floor 1");
        check(DamageFloor.allows(Difficulty.HARD, 0.5f, true), "hard may kill");
        check(!DamageFloor.allows(Difficulty.HARD, 1, false) && DamageFloor.allows(Difficulty.HARD, 2, false),
                "kill_on_hard=false: hard like normal");
    }

    private static void step() throws IOException {
        SurvivalConfig std = cfg("preset=standard\ntemperature.enabled=false\nrest.enabled=false");
        // Warnings come before damage: hints at <= 6 and <= 2, then at 0 the dehydration hint, damage 80 ticks later.
        PlayerSurvival s = new PlayerSurvival();
        s.thirst = 6.005f;
        SurvivalStep.Result r = SurvivalStep.sample(s, std, null, ctx(20, Difficulty.NORMAL, 20));
        check((r.newHints() & Hint.THIRSTY.bit()) != 0 && s.regenBlocked && !s.sprintBlocked, "thirsty at <= 6");
        r = SurvivalStep.sample(s, std, null, ctx(20, Difficulty.NORMAL, 20));
        check(r.newHints() == 0, "hint only once");
        s.thirst = 2;
        r = SurvivalStep.sample(s, std, null, ctx(20, Difficulty.NORMAL, 20));
        check((r.newHints() & Hint.PARCHED.bit()) != 0 && s.sprintBlocked, "no sprint at <= 2");
        s.thirst = 0;
        r = SurvivalStep.sample(s, std, null, ctx(20, Difficulty.NORMAL, 20));
        check((r.newHints() & Hint.DEHYDRATING.bit()) != 0 && r.thirstDamage() == 0, "dehydration hint, no damage yet");
        int samples = 1;
        while (r.thirstDamage() == 0 && samples < 100) {
            r = SurvivalStep.sample(s, std, null, ctx(20, Difficulty.NORMAL, 20));
            samples++;
        }
        check(samples * 20 == 80 && r.thirstDamage() == 1f, "first damage after 80 ticks at 0, got " + samples * 20);
        // Floors through the step.
        s = new PlayerSurvival();
        s.thirst = 0;
        int hits = 0;
        float health = 20;
        for (int i = 0; i < 2000; i++) {
            r = SurvivalStep.sample(s, std, null, ctx(20, Difficulty.NORMAL, health));
            health -= r.thirstDamage();
            hits += r.thirstDamage() > 0 ? 1 : 0;
        }
        check(health == 1f && hits == 19, "normal stops at 1 HP, got " + health);
        s = new PlayerSurvival();
        s.thirst = 0;
        health = 20;
        for (int i = 0; i < 2000 && health > 0; i++) {
            health -= SurvivalStep.sample(s, std, null, ctx(20, Difficulty.HARD, health)).thirstDamage();
        }
        check(health == 0f, "hard may kill");
        s = new PlayerSurvival();
        s.thirst = 0;
        health = 20;
        for (int i = 0; i < 2000; i++) {
            health -= SurvivalStep.sample(s, std, null, ctx(20, Difficulty.EASY, health)).thirstDamage();
        }
        check(health == 10f, "easy stops at 10 HP");
        // Gentle: no damage at all, thirst 0 only blocks regeneration.
        SurvivalConfig gentle = cfg("temperature.enabled=false");
        s = new PlayerSurvival();
        s.thirst = 0;
        health = 20;
        for (int i = 0; i < 500; i++) {
            health -= SurvivalStep.sample(s, gentle, null, ctx(20, Difficulty.HARD, health)).thirstDamage();
        }
        check(health == 20f && s.regenBlocked && (s.hints & Hint.DEHYDRATING.bit()) == 0, "gentle: no damage");
        // Peaceful refills like vanilla hunger and pauses effects.
        s = new PlayerSurvival();
        s.thirst = 3;
        r = SurvivalStep.sample(s, std, null, ctx(20, Difficulty.PEACEFUL, 20));
        check(s.thirst == 5 && !s.regenBlocked && !s.sprintBlocked && r.newHints() == 0, "peaceful refill +2 per 20 ticks");
        // Creative/spectator: untouched.
        s = new PlayerSurvival();
        s.thirst = 7;
        s.pendingExhaustion = 40;
        r = SurvivalStep.sample(s, std, null, new Context(20, Difficulty.HARD, 20, true, false, false));
        check(s.thirst == 7 && r == SurvivalStep.Result.NONE && s.pendingExhaustion == 0, "exempt player untouched");
        // Master switch off: nothing changes.
        s = new PlayerSurvival();
        SurvivalStep.sample(s, cfg("enabled=false"), null, ctx(2400, Difficulty.HARD, 20));
        check(s.thirst == 20, "disabled: no drain");
        // Exhaustion drains.
        s = new PlayerSurvival();
        s.pendingExhaustion = 8;
        SurvivalStep.sample(s, std, null, ctx(0, Difficulty.NORMAL, 20));
        check(near(s.thirst, 19) && s.pendingExhaustion == 0, "8 exhaustion = 1 thirst");
        // Hints switch off: nothing is recorded (so turning them on later still teaches).
        s = new PlayerSurvival();
        s.thirst = 1;
        SurvivalStep.sample(s, cfg("preset=standard\nhints.enabled=false"), null, ctx(20, Difficulty.NORMAL, 20));
        check(s.hints == 0, "hints off records nothing");
    }

    static Inputs in(float biome, int y, boolean sky, boolean night, boolean rain, boolean heavy, boolean wet,
                     boolean water, int heat, int leather, int metal, boolean fire) {
        return new Inputs(biome, y, sky, night, rain, heavy, wet, water, heat, leather, metal, fire, true);
    }

    private static void temperature() throws IOException {
        SurvivalConfig c = SurvivalConfig.DEFAULTS;
        TemperatureModel.Breakdown b = TemperatureModel.target(in(0.7f, 64, true, false, false, false, false, false, 0, 0, 0, false), c);
        check(near(b.base(), -0.4) && near(b.target(), -0.4), "forest about 0");
        check(near(TemperatureModel.target(in(2f, 64, true, false, false, false, false, false, 0, 0, 0, false), c).target(), 10),
                "desert +10");
        check(near(TemperatureModel.target(in(0.25f, 64, true, false, false, false, false, false, 0, 0, 0, false), c).target(), -4),
                "taiga -4");
        check(near(TemperatureModel.target(in(-0.7f, 64, true, false, false, false, false, false, 0, 0, 0, false), c).target(), -10),
                "frozen peaks clamped -10");
        b = TemperatureModel.target(in(0.75f, 257, true, false, false, false, false, false, 0, 0, 0, false), c);
        check(near(b.altitude(), -157 / 25.0), "altitude -1 per 25 above y 100: " + b.altitude());
        check(near(TemperatureModel.target(in(0.75f, 257, true, false, false, false, false, false, 0, 0, 0, false),
                cfg("temperature.altitude_cold=false")).altitude(), 0), "altitude switch");
        check(near(TemperatureModel.target(in(0.75f, 100, true, false, false, false, false, false, 0, 0, 0, false), c).altitude(), 0),
                "no altitude at y 100");
        b = TemperatureModel.target(in(0.75f, 64, true, true, true, false, true, false, 0, 0, 0, false), c);
        check(near(b.night(), -2) && near(b.weather(), -2) && near(b.wet(), -2) && near(b.target(), -6), "night, rain, wet");
        b = TemperatureModel.target(in(0.75f, 64, true, false, true, true, false, false, 0, 0, 0, false), c);
        check(near(b.weather(), -3), "thunder/snow -3");
        b = TemperatureModel.target(in(0.25f, 64, false, true, false, false, false, false, 0, 0, 0, false), c);
        check(near(b.night(), 0) && near(b.target(), -2), "shelter: no night term, pulled halfway");
        b = TemperatureModel.target(in(0.25f, 64, true, false, false, false, false, false, TemperatureModel.HEAT_STRONG, 0, 0, false), c);
        check(near(b.heat(), 5) && near(b.target(), 1), "campfire +5");
        b = TemperatureModel.target(in(-0.7f, 64, true, false, false, false, false, false, TemperatureModel.HEAT_STRONG, 0, 0, false), c);
        check(near(b.target(), -5), "campfire on a frozen peak: -10 + 5");
        b = TemperatureModel.target(in(-0.87f, 216, true, true, false, true, false, false, TemperatureModel.HEAT_STRONG, 0, 0, false), c);
        check(near(b.target(), -5), "campfire on a summit at night in a snowstorm: environment capped at -10, then +5");
        b = TemperatureModel.target(in(-0.87f, 216, true, true, false, false, false, false, 0, 4, 0, false), c);
        check(near(b.target(), -6), "full leather on the summit: -10 + 4");
        b = TemperatureModel.target(in(0.6f, 64, true, false, false, false, false, false, TemperatureModel.HEAT_STRONG, 0, 0, false), c);
        check(near(b.target(), 2), "heat never above +2");
        check(near(TemperatureModel.target(in(2f, 64, true, false, false, false, false, false, TemperatureModel.HEAT_STRONG, 0, 0, false), c).heat(), 0),
                "no heat term when warm");
        b = TemperatureModel.target(in(0.25f, 64, true, false, false, false, false, false, 0, 4, 0, false), c);
        check(near(b.clothing(), 4) && near(b.target(), 0), "four leather pieces cancel -4");
        b = TemperatureModel.target(in(0.6f, 64, true, false, false, false, false, false, 0, 4, 0, false), c);
        check(near(b.target(), 0), "leather never warms above 0: " + b.target());
        b = TemperatureModel.target(in(1.5f, 64, true, false, false, false, false, false, 0, 0, 4, false), c);
        check(near(b.clothing(), 2) && near(b.target(), 8), "metal armour +0.5 each in heat");
        check(near(TemperatureModel.target(in(2f, 64, true, false, false, false, false, false, 0, 0, 0, true), c).target(), 0),
                "fire resistance ignores heat");
        check(near(TemperatureModel.target(in(2f, 64, true, false, false, false, true, true, 0, 0, 0, false), c).target(), 0),
                "standing in water caps at 0");
        check(TemperatureModel.target(new Inputs(-0.7f, 300, true, true, true, true, true, false, 0, 0, 0, false, false), c)
                .inactive(), "inactive dimension");
        // Rate: 0.10/s dry, doubled wet; from 0 to Freezing (9) at the standard rate: 90 s dry, 45 s wet.
        float t = 0;
        int ticks = 0;
        while (TemperatureModel.zone(t) != Zone.FREEZING && ticks < 100_000) {
            t = TemperatureModel.step(t, -10, 20, false, 10);
            ticks += 20;
        }
        check(Math.abs(ticks - 1800) <= 20,"standard dry: 90 s from comfortable 0 to freezing, got " + ticks / 20);
        t = 0;
        ticks = 0;
        while (TemperatureModel.zone(t) != Zone.FREEZING && ticks < 100_000) {
            t = TemperatureModel.step(t, -10, 20, true, 10);
            ticks += 20;
        }
        check(Math.abs(ticks - 900) <= 20, "standard wet: 45 s, got " + ticks / 20);
        check(TemperatureModel.step(1, 1.05f, 20, false, 10) == 1.05f, "no overshoot");
        check(TemperatureModel.step(Float.NaN, 0, 20, false, 10) == 0, "NaN body repaired");
        check(TemperatureModel.zone(3.9f) == Zone.COMFORTABLE && TemperatureModel.zone(-4) == Zone.COLD
                && TemperatureModel.zone(7) == Zone.VERY_HOT && TemperatureModel.zone(-9) == Zone.FREEZING
                && TemperatureModel.zone(10) == Zone.OVERHEATING, "zone boundaries");
        check(TemperatureModel.heatThirstMultiplier(Zone.HOT) == 1.5f && TemperatureModel.heatThirstMultiplier(Zone.OVERHEATING) == 2f
                && TemperatureModel.heatThirstMultiplier(Zone.FREEZING) == 1f, "heat thirst multipliers");
        // Through the step: cold effects and damage on standard, only above the floor; gentle never hurts.
        SurvivalConfig std = cfg("preset=standard\nthirst.enabled=false\nrest.enabled=false");
        PlayerSurvival s = new PlayerSurvival();
        Inputs peak = in(-0.7f, 257, true, true, true, true, true, false, 0, 0, 0, false);
        float health = 20;
        int firstHit = -1;
        int hintAt = -1;
        for (int i = 1; i <= 400; i++) {
            SurvivalStep.Result r = SurvivalStep.sample(s, std, peak, ctx(20, Difficulty.NORMAL, health));
            if (hintAt < 0 && (r.newHints() & Hint.FREEZING.bit()) != 0) {
                hintAt = i;
            }
            if (firstHit < 0 && r.temperatureDamage() > 0) {
                firstHit = i;
            }
            health -= r.temperatureDamage();
        }
        check(s.zone == Zone.FREEZING && s.slowed && (s.hints & Hint.COLD.bit()) != 0 && (s.hints & Hint.VERY_COLD.bit()) != 0,
                "summit night storm freezes");
        // The entering sample counts towards the 100-tick interval: the hit lands 4 samples (80 ticks) after the hint.
        check(hintAt > 0 && firstHit == hintAt + 4, "freezing hint one interval before the first hit: " + hintAt + "/" + firstHit);
        check(health == 1f, "normal floor for cold too");
        check(near(SurvivalStep.coldExhaustionBonus(s, std, false), 0.25) && SurvivalStep.coldExhaustionBonus(s, std, true) == 0,
                "cold exhaustion +25 %, not in peaceful");
        s = new PlayerSurvival();
        health = 20;
        for (int i = 0; i < 400; i++) {
            health -= SurvivalStep.sample(s, cfg("thirst.enabled=false"), peak, ctx(20, Difficulty.HARD, health))
                    .temperatureDamage();
        }
        check(health == 20f && s.zone == Zone.FREEZING, "gentle: freezing never hurts");
        s = new PlayerSurvival();
        for (int i = 0; i < 400; i++) {
            SurvivalStep.sample(s, std, in(2f, 64, true, false, false, false, false, false, 0, 0, 4, false),
                    ctx(20, Difficulty.NORMAL, 20));
        }
        check(s.zone == Zone.OVERHEATING && s.regenBlocked && !s.slowed, "desert in metal armour overheats");
        s = new PlayerSurvival();
        SurvivalStep.sample(s, cfg("temperature.enabled=false"), peak, ctx(20, Difficulty.NORMAL, 20));
        check(s.zone == Zone.COMFORTABLE && s.lastBreakdown == null, "temperature switch off");
    }

    private static void meals() throws IOException {
        check(near(MealMemory.multiplier(0, 40, 20), 1) && near(MealMemory.multiplier(1, 40, 20), 0.8)
                && near(MealMemory.multiplier(3, 40, 20), 0.4) && near(MealMemory.multiplier(9, 40, 20), 0.4),
                "standard multipliers down to 40 %");
        check(near(MealMemory.multiplier(5, 70, 20), 0.7), "gentle floor 70 %");
        SurvivalConfig std = cfg("preset=standard");
        // Never below the floor, for every nutrition and repeat count.
        for (int n = 1; n <= 20; n++) {
            for (int k = 0; k <= 10; k++) {
                MealMemory m = new MealMemory();
                for (int i = 0; i < k; i++) {
                    m.record(new Meal("minecraft:x", Group.NONE, false, false), 32);
                }
                MealMemory.Scaled sc = m.eat(new Meal("minecraft:x", Group.NONE, false, false), n, n * 1.2f,
                        cfg("preset=standard\nfood_variety.memory=32"));
                check(sc.nutrition() >= n * 0.4f - 1e-3 && sc.nutrition() >= 1 && sc.saturation() >= n * 1.2f * 0.4f - 1e-3,
                        "never below the floor n=" + n + " k=" + k);
                check(sc.nutrition() <= n, "never above the original without well fed");
            }
        }
        MealMemory m = new MealMemory();
        MealMemory.Scaled bread1 = m.eat(new Meal("minecraft:bread", Group.GRAIN, true, false), 5, 6, std);
        check(bread1.nutrition() == 5 && !bread1.wellFed(), "first bread full value");
        MealMemory.Scaled bread2 = m.eat(new Meal("minecraft:bread", Group.GRAIN, true, false), 5, 6, std);
        check(bread2.nutrition() == 4 && near(bread2.multiplier(), 0.8), "second bread 80 %");
        MealMemory.Scaled stew = m.eat(new Meal("minecraft:rabbit_stew", Group.MEAL, true, false), 10, 12, std);
        check(stew.wellFed() && near(stew.saturation(), 14), "two prepared groups = well fed, +2 saturation");
        MealMemory raw = new MealMemory();
        raw.eat(new Meal("minecraft:apple", Group.PLANT, false, false), 4, 2.4f, std);
        raw.eat(new Meal("minecraft:cooked_cod", Group.FISH, false, false), 5, 6, std);
        MealMemory.Scaled beef = raw.eat(new Meal("minecraft:beef", Group.NONE, false, true), 3, 1.8f, std);
        check(!beef.wellFed() && raw.groupScore() == 2, "raw meat never makes well fed");
        MealMemory.Scaled cookie = raw.eat(new Meal("minecraft:cookie", Group.SWEET, false, false), 2, 0.4f, std);
        check(cookie.wellFed(), "three plain groups = well fed");
        MealMemory cap = new MealMemory();
        for (int i = 0; i < 20; i++) {
            cap.record(new Meal("minecraft:i" + i, Group.NONE, false, false), 8);
        }
        check(cap.meals().size() == 8 && cap.meals().get(0).id().equals("minecraft:i12"), "ring buffer keeps the last 8");
    }

    private static void rest() throws IOException {
        check(near(Tiredness.step(0, 24_000, 0, false, false, 600), 40), "40 per game day awake");
        check(near(Tiredness.step(10, 40, 0, true, false, 600), 9), "sitting -1 per 40 ticks");
        check(near(Tiredness.step(10, 40, 0, true, true, 600), 8), "x2 at a campfire");
        check(near(Tiredness.step(0, 0, 8, false, false, 600), 2), "exhaustion: 1 per 4.0");
        check(Tiredness.step(99, 24_000, 100, false, false, 600) == 100 && Tiredness.step(1, 4000, 0, true, false, 600) == 0, "clamp");
        check(Tiredness.regenFactor(60) == 0.8f && Tiredness.regenFactor(59) == 1f && Tiredness.maxFactor(85) == 0.8f, "thresholds");
        PlayerSurvival s = new PlayerSurvival();
        s.tiredness = 90;
        for (int i = 0; i < 10; i++) {
            SurvivalStep.sample(s, cfg("preset=standard"), null, ctx(20, Difficulty.NORMAL, 20));
        }
        check(s.miningSlowed && (s.hints & Hint.TIRED.bit()) != 0, "exhausted slows mining, tired hint");
        float before = s.tiredness;
        SurvivalStep.sample(s, cfg("preset=standard"), null, ctx(20, Difficulty.PEACEFUL, 20));
        check(s.tiredness == before && !s.miningSlowed, "peaceful pauses tiredness");
    }

    private static void state() {
        PlayerSurvival s = new PlayerSurvival();
        s.thirst = 12.5f;
        s.body = -6.25f;
        s.wetTicks = 300;
        s.tiredness = 42;
        s.hints = Hint.COLD.bit() | Hint.THIRSTY.bit();
        s.meals.record(new Meal("minecraft:bread", Group.GRAIN, true, false), 8);
        s.meals.record(new Meal("minecraft:beef", Group.NONE, false, true), 8);
        CompoundTag tag = SurvivalData.write(s);
        check(tag.getInt("v") == PlayerSurvival.SCHEMA, "schema version written");
        PlayerSurvival back = SurvivalData.read(tag);
        check(back.thirst == 12.5f && back.body == -6.25f && back.wetTicks == 300 && back.tiredness == 42
                && back.hints == s.hints && back.meals.meals().equals(s.meals.meals())
                && back.zone == Zone.COLD, "codec round trip");
        CompoundTag bad = new CompoundTag();
        bad.putFloat("thirst", Float.NaN);
        bad.putFloat("body", 99);
        bad.putInt("wet", -4);
        bad.putFloat("tired", Float.POSITIVE_INFINITY);
        bad.putInt("hints", -1);
        bad.putInt("v", 99);
        PlayerSurvival repaired = SurvivalData.read(bad);
        check(repaired.thirst == 20 && repaired.body == 10 && repaired.wetTicks == 0 && repaired.tiredness == 0
                && repaired.hints == Hint.allBits(), "bad values sanitised");
        PlayerSurvival empty = SurvivalData.read(new CompoundTag());
        check(empty.thirst == 20 && empty.body == 0, "missing keys: generous defaults (full thirst)");
        back.resetOnDeath();
        check(back.thirst == 20 && back.body == 0 && back.tiredness == 0 && back.meals.meals().isEmpty()
                && back.hints == s.hints, "death resets values, keeps hints");
    }

    private static void stamina() throws IOException {
        SurvivalConfig std = cfg("preset=standard");
        PlayerSurvival s = new PlayerSurvival();
        check(SurvivalStep.staminaRegenFactor(s, std, false) == 1f && SurvivalStep.staminaMaxFactor(s, std, false) == 1f,
                "rested, watered, comfortable: no change");
        s.thirst = 5;
        s.body = -5;
        s.sanitize();
        s.tiredness = 90;
        // 0.5 * 0.8 * 0.8 = 0.32 would be below survival's own floor: the contribution stops at 0.5.
        check(near(SurvivalStep.staminaRegenFactor(s, std, false), SurvivalStep.STAMINA_REGEN_FLOOR),
                "thirst x0.5, cold x0.8, tired x0.8 = 0.32 -> floor 0.5");
        check(near(SurvivalStep.staminaMaxFactor(s, std, false), 0.8), "exhausted max x0.8");
        s.thirst = 5;
        s.body = 0;
        s.sanitize();
        s.tiredness = 0;
        check(near(SurvivalStep.staminaRegenFactor(s, std, false), 0.5), "thirst alone x0.5");
        s.body = -5;
        s.sanitize();
        check(near(SurvivalStep.staminaRegenFactor(s, std, false), 0.5), "thirst + cold 0.4 -> floor 0.5");
        s.thirst = 20;
        check(near(SurvivalStep.staminaRegenFactor(s, std, false), 0.8), "cold alone x0.8 (above the floor)");
        check(SurvivalStep.STAMINA_MAX_FLOOR == 0.6f && SurvivalStep.STAMINA_REGEN_FLOOR == 0.5f,
                "floors are the ones combat clamps to (StaminaBridge.MIN_REGEN/MIN_MAX)");
        // The documented worst case: combat's own sprint, shield and low food (1/8) times survival's floor (1/2).
        check(near(0.5 * 0.5 * 0.5 * SurvivalStep.STAMINA_REGEN_FLOOR, 1.0 / 16), "worst regen 1/16");
        check(near(0.5 * SurvivalStep.STAMINA_MAX_FLOOR, 0.3), "worst max 0.3 (starving 0.5 x survival 0.6)");
        check(SurvivalStep.staminaRegenFactor(s, std, true) == 1f, "peaceful: none");
        check(SurvivalStep.staminaRegenFactor(s, cfg("rest.stamina_bridge=false"), false) == 1f, "bridge switch");
    }

    private static void drinks() throws IOException {
        Map<String, DrinkMap.Drink> map = new HashMap<>();
        try (Reader r = Files.newBufferedReader(RES.resolve("data/jonacraft_survival/jonacraft_survival/drinks/vanilla.json"))) {
            DrinkMap.parse(JsonParser.parseReader(r), map, "vanilla.json");
        }
        check(map.get("minecraft:potion").harmlessOnly() && map.get("minecraft:suspicious_stew").harmlessOnly()
                && !map.get("minecraft:milk_bucket").harmlessOnly(), "potions and stews give no thirst when harmful (data)");
        check(map.get("minecraft:milk_bucket").thirst() == 6 && map.get("minecraft:melon_slice").thirst() == 1
                && map.get("minecraft:potion").thirst() == 2, "default drinks map");
        DrinkMap.parse(JsonParser.parseString("{\"drinks\":{\"minecraft:a\":{\"thirst\":99,\"quality\":\"murky\"},"
                + "\"bad id!\":{\"thirst\":1},\"minecraft:b\":{\"thirst\":2,\"quality\":\"lava\"}}}"), map, "test");
        check(map.get("minecraft:a").thirst() == 20 && map.get("minecraft:a").quality() == WaterQuality.MURKY, "clamped entry");
        check(!map.containsKey("bad id!") && !map.containsKey("minecraft:b"), "bad entries skipped");
    }

    private static void sprintAndCauldron() throws IOException {
        SurvivalConfig std = cfg("preset=standard");
        PlayerSurvival s = new PlayerSurvival();
        s.thirst = 2;
        SurvivalStep.sample(s, std, null, ctx(20, Difficulty.NORMAL, 20));
        check(s.sprintBlocked, "thirst 2: sprint blocked");
        check(SurvivalStep.mustStopSprint(s, std, false, false), "server stops a sprinting player at thirst 2");
        check(!SurvivalStep.mustStopSprint(s, std, true, false) && !SurvivalStep.mustStopSprint(s, std, false, true),
                "not while riding, not when able to fly");
        check(!SurvivalStep.mustStopSprint(s, cfg("thirst.enabled=false"), false, false), "thirst switch off: no stop");
        s.thirst = 5;
        SurvivalStep.sample(s, std, null, ctx(20, Difficulty.NORMAL, 20));
        check(!s.sprintBlocked && !SurvivalStep.mustStopSprint(s, std, false, false), "thirst 5: sprinting allowed");
        // Cauldron: a level only for a sip that gains thirst.
        check(!ThirstRules.cauldronGivesThirst(20f, 1000, 0), "full thirst: no level taken");
        check(!ThirstRules.cauldronGivesThirst(10f, 1010, 1000), "cooldown: no level taken");
        check(ThirstRules.cauldronGivesThirst(10f, 1020, 1000), "after the cooldown: level taken");
        check(ThirstRules.cauldronGivesThirst(19f, 1020, 1000), "clamped gain (19 + 2 -> 20) still takes a level");
    }

    private static void hooks() throws IOException {
        // Mapping hook -> mechanic.
        check(HookTable.mechanicsOff(java.util.EnumSet.noneOf(HookTable.Hook.class)).isEmpty(), "no missing hook: nothing off");
        check(HookTable.mechanicsOff(Set.of(HookTable.Hook.FINISH_USING)).equals(Set.of(HookTable.Mechanic.THIRST)),
                "completeUsingItem -> thirst off");
        check(HookTable.mechanicsOff(Set.of(HookTable.Hook.BIOME_TEMPERATURE)).equals(Set.of(HookTable.Mechanic.TEMPERATURE)),
                "biome accessor -> temperature off");
        check(HookTable.mechanicsOff(Set.of(HookTable.Hook.EAT)).equals(Set.of(HookTable.Mechanic.FOOD_VARIETY)),
                "Player.eat -> food variety off");
        check(HookTable.mechanicsOff(Set.of(HookTable.Hook.BOTTLE_MARK, HookTable.Hook.REGEN)).equals(
                Set.of(HookTable.Mechanic.WATER_QUALITY, HookTable.Mechanic.REGEN_BLOCK)), "two hooks, two mechanics");
        Set<String> ids = new TreeSet<>();
        for (HookTable.Hook h : HookTable.Hook.values()) {
            check(ids.add(h.id) && h.property().endsWith(h.id), "hook id unique: " + h.id);
            check(h.missingLine().contains(h.target) && h.missingLine().contains("not applied")
                    && h.missingLine().contains(h.mechanic.label), "log line names target and mechanic: " + h.id);
        }
        // Runtime effect: a missing hook switches the mechanic off through the config, and back on.
        SurvivalConfig std = cfg("preset=standard");
        check(std.thirstOn() && std.temperatureOn() && std.foodVarietyOn() && std.regenBlockOn(), "all on by default");
        HookStatus.setOff(HookTable.mechanicsOff(Set.of(HookTable.Hook.FINISH_USING, HookTable.Hook.EAT)));
        try {
            check(!std.thirstOn() && !std.foodVarietyOn() && std.temperatureOn(), "missing hooks switch exactly their mechanics off");
            PlayerSurvival s = new PlayerSurvival();
            s.thirst = 1;
            SurvivalStep.sample(s, std, null, ctx(20, Difficulty.NORMAL, 20));
            check(!s.regenBlocked && !s.sprintBlocked && s.thirst == 1f, "thirst off: no thirst effects, no drain");
        } finally {
            HookStatus.setOff(java.util.EnumSet.noneOf(HookTable.Mechanic.class));
        }
        HookStatus.setOff(Set.of(HookTable.Mechanic.REGEN_BLOCK));
        try {
            PlayerSurvival s = new PlayerSurvival();
            s.thirst = 3;
            SurvivalStep.sample(s, std, null, ctx(20, Difficulty.NORMAL, 20));
            check(!s.regenBlocked, "regeneration hook missing: regeneration is never reported as blocked");
        } finally {
            HookStatus.setOff(java.util.EnumSet.noneOf(HookTable.Mechanic.class));
        }
        PlayerSurvival s = new PlayerSurvival();
        s.thirst = 3;
        SurvivalStep.sample(s, std, null, ctx(20, Difficulty.NORMAL, 20));
        check(s.regenBlocked, "regeneration blocked again once the hooks are back");
        // The plugin's check on synthetic classes: a call of the handler from another method counts, the handler alone does not.
        ClassNode target = new ClassNode();
        target.name = "net/minecraft/Target";
        MethodNode handler = new MethodNode(0, "handler$zzz$" + HookTable.Hook.REGEN.handler, "()V", null, null);
        handler.instructions.add(new InsnNode(Opcodes.RETURN));
        target.methods.add(handler);
        check(!SurvivalMixinPlugin.applied(target, HookTable.Hook.REGEN), "handler merged but never called: missing");
        MethodNode tick = new MethodNode(0, "tick", "()V", null, null);
        tick.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "net/minecraft/Target", handler.name, "()V"));
        tick.instructions.add(new InsnNode(Opcodes.RETURN));
        target.methods.add(tick);
        check(SurvivalMixinPlugin.applied(target, HookTable.Hook.REGEN), "handler called from tick: applied");
        check(!SurvivalMixinPlugin.applied(target, HookTable.Hook.EAT), "another hook's handler is not confused");
        ClassNode bottle = new ClassNode();
        bottle.name = "net/minecraft/Bottle";
        check(!SurvivalMixinPlugin.applied(bottle, HookTable.Hook.BOTTLE_MARK), "wrap target untouched: missing");
        bottle.methods.add(new MethodNode(0, "wrapOperation$zjl000$jonacraft_survival$"
                + HookTable.Hook.BOTTLE_MARK.handler, "()V", null, null));
        check(SurvivalMixinPlugin.applied(bottle, HookTable.Hook.BOTTLE_MARK), "generated WrapOperation method: applied");
        ClassNode biome = new ClassNode();
        biome.name = "net/minecraft/Biome";
        check(!SurvivalMixinPlugin.applied(biome, HookTable.Hook.BIOME_TEMPERATURE), "accessor not defined: missing");
        biome.methods.add(new MethodNode(1, HookTable.Hook.BIOME_TEMPERATURE.handler, "()F", null, null));
        check(SurvivalMixinPlugin.applied(biome, HookTable.Hook.BIOME_TEMPERATURE), "accessor defined: applied");
        // Sources: every hook has its handler in its mixin class, the configs list the class on the right side, every
        // injection is optional and the configs are not required.
        Set<String> checkedMixins = new TreeSet<>();
        for (HookTable.Hook h : HookTable.Hook.values()) {
            String dir = h.side == HookTable.Side.CLIENT ? "client/mixin/" : "mixin/";
            String src = Files.readString(SRC.resolve("io/github/codingjona/jonacraft/survival/" + dir + h.mixin + ".java"));
            check(src.contains(h.handler), "handler " + h.handler + " in " + h.mixin);
            String cfgText = Files.readString(RES.resolve(h.side == HookTable.Side.CLIENT
                    ? "jonacraft_survival.client.mixins.json" : "jonacraft_survival.mixins.json"));
            check(cfgText.contains("\"" + h.mixin + "\""), h.mixin + " listed in its config");
            if (!h.defined && checkedMixins.add(h.mixin)) {
                int annotations = 0;
                for (String a : List.of("@Inject(", "@WrapOperation(", "@ModifyExpressionValue(", "@ModifyVariable(")) {
                    annotations += src.split(java.util.regex.Pattern.quote(a), -1).length - 1;
                }
                int optional = src.split(java.util.regex.Pattern.quote("require = 0"), -1).length - 1;
                check(annotations > 0 && annotations == optional, h.mixin + ": every injection has require = 0");
            }
        }
        for (String name : List.of("jonacraft_survival.mixins.json", "jonacraft_survival.client.mixins.json")) {
            String text = Files.readString(RES.resolve(name));
            check(text.contains("\"required\": false") && text.contains("\"defaultRequire\": 0"), name + " is optional");
        }
    }

    private static Set<String> keys(Path file) throws IOException {
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return new TreeSet<>(JsonParser.parseReader(r).getAsJsonObject().keySet());
        }
    }

    static String norm(Path p) {
        return p.toString().replace('\\', '/');
    }

    private static void resources() throws IOException {
        Path lang = RES.resolve("assets/jonacraft_survival/lang");
        Set<String> en = keys(lang.resolve("en_us.json"));
        Set<String> de = keys(lang.resolve("de_de.json"));
        check(en.equals(de), "en_us and de_de have the same keys");
        for (Hint h : Hint.values()) {
            check(en.contains(h.langKey()), "lang for " + h.langKey());
        }
        check(en.contains(Hint.THIRSTY.langKey() + ".no_hand"), "lang for the thirsty hint without hand drinking");
        // Every key the command code names is in the lang files (feedback is never hard-coded).
        String commands = Files.readString(SRC.resolve("io/github/codingjona/jonacraft/survival/rules/SurvivalCommands.java"));
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("tr\\(\"([a-z._]+)\"").matcher(commands);
        int found = 0;
        while (m.find()) {
            found++;
            check(en.contains("command.jonacraft_survival." + m.group(1)), "command lang key " + m.group(1));
        }
        check(found >= 20 && !commands.contains("Component.literal"), "command feedback is lang keys only");
        for (Zone z : Zone.values()) {
            check(en.contains("hud.jonacraft_survival.zone." + z.id()), "lang for zone " + z.id());
        }
        for (WaterQuality q : WaterQuality.values()) {
            check(q == WaterQuality.FRESH || en.contains("tooltip.jonacraft_survival.water." + q.id()), "tooltip " + q);
        }
        for (String t : List.of("dehydration", "overheating")) {
            check(en.contains("death.attack.jonacraft_survival." + t) && en.contains("death.attack.jonacraft_survival." + t + ".player"),
                    "death messages " + t);
            check(Files.exists(RES.resolve("data/jonacraft_survival/damage_type/" + t + ".json")), "damage type " + t);
        }
        // Every JSON parses; every tag the code names exists as a data file.
        List<String> jsonFiles = new ArrayList<>();
        try (Stream<Path> files = Files.walk(RES)) {
            for (Path p : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".json"))::iterator) {
                try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                    JsonElement e = JsonParser.parseReader(r);
                    check(e.isJsonObject(), "json object " + norm(p));
                }
                jsonFiles.add(norm(RES.relativize(p)));
            }
        }
        String tags = "data/jonacraft_survival/tags/";
        for (String t : List.of("worldgen/biome/murky_water", "worldgen/biome/salty_water", "block/heat_source/strong",
                "block/heat_source/weak", "block/rest_campfires", "item/warm_clothing", "item/hot_clothing",
                "item/prepared", "item/no_well_fed", "entity_type/seats")) {
            check(jsonFiles.contains(tags + t + ".json"), "tag file " + t);
        }
        for (Group g : Group.values()) {
            check(g == Group.NONE || jsonFiles.contains(tags + "item/food_group/" + g.id() + ".json"), "food group tag " + g);
        }
        try (Reader r = Files.newBufferedReader(RES.resolve(tags + "entity_type/seats.json"))) {
            JsonObject seat = JsonParser.parseReader(r).getAsJsonObject().getAsJsonArray("values").get(0).getAsJsonObject();
            check(seat.get("id").getAsString().equals("jonacraft_furniture:seat") && !seat.get("required").getAsBoolean(),
                    "furniture seat is an optional tag entry (no compile dependency)");
        }
        // Mixin configs name existing classes; client mixins only in the client list; fabric.mod.json entrypoints exist.
        for (String cfgName : List.of("jonacraft_survival.mixins.json", "jonacraft_survival.client.mixins.json")) {
            JsonObject o;
            try (Reader r = Files.newBufferedReader(RES.resolve(cfgName))) {
                o = JsonParser.parseReader(r).getAsJsonObject();
            }
            String pkg = o.get("package").getAsString();
            check(o.get("plugin").getAsString().endsWith("SurvivalMixinPlugin"), "gated by the master switch " + cfgName);
            for (String list : List.of("mixins", "client")) {
                if (!o.has(list)) {
                    continue;
                }
                for (JsonElement e : o.getAsJsonArray(list)) {
                    Path java = SRC.resolve((pkg + "." + e.getAsString()).replace('.', '/') + ".java");
                    check(Files.exists(java), "mixin class " + norm(java));
                    check(norm(java).contains("/client/") == cfgName.contains("client"), "side of " + norm(java));
                }
            }
        }
        String mod = Files.readString(RES.resolve("fabric.mod.json"));
        check(mod.contains("survival.JonaCraftSurvival\"") && mod.contains("survival.client.JonaCraftSurvivalClient\""),
                "entrypoints");
        check(!mod.contains("\"jonacraft_core\": \">") && !mod.contains("\"depends\": {\n    \"jonacraft"), "no hard dependency on Core");
        // Common code never touches client classes; only CoreStaminaHook touches Core.
        try (Stream<Path> files = Files.walk(SRC)) {
            for (Path p : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
                String path = norm(p);
                String text = Files.readString(p);
                if (!path.contains("/client/")) {
                    check(!text.contains("net.minecraft.client.") && !text.contains("survival.client."),
                            "common class without client imports: " + path);
                }
                if (!path.endsWith("rules/CoreStaminaHook.java")) {
                    check(!text.contains("import io.github.codingjona.jonacraft.core."), "only CoreStaminaHook imports Core: " + path);
                }
                if (path.contains("/logic/")) {
                    check(!text.contains("import net.minecraft") && !text.contains("import net.fabricmc"),
                            "logic is pure Java: " + path);
                }
            }
        }
    }
}
