package io.github.codingjona.jonacraft.survival.rules;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.codingjona.jonacraft.survival.logic.Hint;
import io.github.codingjona.jonacraft.survival.logic.PlayerSurvival;
import io.github.codingjona.jonacraft.survival.logic.SurvivalConfig;
import io.github.codingjona.jonacraft.survival.logic.SurvivalStep;
import io.github.codingjona.jonacraft.survival.logic.TemperatureModel;
import io.github.codingjona.jonacraft.survival.logic.ThirstRules;
import io.github.codingjona.jonacraft.survival.logic.Tiredness;
import java.util.Locale;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;

/**
 * {@code /jcsurvival} (permission level 2): show/set a player's values, inspect the temperature inputs, probe a
 * position, and {@code debug} commands that run the real per-player update on a Fabric fake player, so a headless
 * server can show thirst, drinking, temperature and the damage floor with real world inputs.
 */
public final class SurvivalCommands {
    private SurvivalCommands() {}

    static final GameProfile DEBUG_PROFILE = new GameProfile(
            UUID.nameUUIDFromBytes("jonacraft_survival_debug".getBytes(java.nio.charset.StandardCharsets.UTF_8)),
            "[JonaCraft survival debug]");

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("jcsurvival").requires(s -> s.hasPermission(2))
                .then(Commands.literal("config").executes(c -> say(c, "config: " + SurvivalServer.config.describe()
                        + " | drinks map entries=" + DrinkMap.size())))
                .then(Commands.literal("show")
                        .executes(c -> show(c, c.getSource().getPlayerOrException()))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(c -> show(c, EntityArgument.getPlayer(c, "player")))))
                .then(Commands.literal("inspect")
                        .executes(c -> inspect(c, c.getSource().getPlayerOrException()))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(c -> inspect(c, EntityArgument.getPlayer(c, "player")))))
                .then(Commands.literal("set").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("value_name", StringArgumentType.word())
                                .suggests((c, b) -> {
                                    b.suggest("thirst");
                                    b.suggest("temperature");
                                    b.suggest("tiredness");
                                    return b.buildFuture();
                                })
                                .then(Commands.argument("value", FloatArgumentType.floatArg())
                                        .executes(SurvivalCommands::set)))))
                .then(Commands.literal("hints").then(Commands.literal("reset")
                        .then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                            ServerPlayer p = EntityArgument.getPlayer(c, "player");
                            SurvivalData.of(p).hints = 0;
                            return say(c, "hints reset for " + p.getScoreboardName());
                        }))))
                .then(Commands.literal("probe").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(c -> probe(c, BlockPosArgument.getLoadedBlockPos(c, "pos")))))
                .then(Commands.literal("debug")
                        .then(Commands.literal("sim").then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 7200))
                                        .executes(c -> sim(c, true))
                                        .then(Commands.literal("keep").executes(c -> sim(c, false))))))
                        .then(Commands.literal("drink").then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(SurvivalCommands::drink)))
                        .then(Commands.literal("floor").then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .then(Commands.argument("health", FloatArgumentType.floatArg(1f, 20f))
                                        .executes(SurvivalCommands::floor))))
                        .then(Commands.literal("fake").then(Commands.argument("value_name", StringArgumentType.word())
                                .then(Commands.argument("value", FloatArgumentType.floatArg())
                                        .executes(SurvivalCommands::setFake))))));
    }

    static int say(CommandContext<CommandSourceStack> c, String line) {
        c.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    static String values(ServerPlayer p, PlayerSurvival s) {
        boolean peaceful = p.level().getDifficulty() == Difficulty.PEACEFUL;
        SurvivalConfig cfg = SurvivalServer.config;
        return String.format(Locale.ROOT,
                "%s: thirst=%.2f/20 body=%.2f zone=%s wet=%dt tiredness=%.1f health=%.1f regenBlocked=%s"
                        + " noSprint=%s slowed=%s miningSlowed=%s wellFed=%s meals=%d hints=%s stamina regen x%.2f max x%.2f",
                p.getScoreboardName(), s.thirst, s.body, s.zone.id(), s.wetTicks, s.tiredness, p.getHealth(),
                s.regenBlocked, s.sprintBlocked, s.slowed, s.miningSlowed, s.wellFed, s.meals.meals().size(),
                Integer.toBinaryString(s.hints), SurvivalStep.staminaRegenFactor(s, cfg, peaceful),
                SurvivalStep.staminaMaxFactor(s, cfg, peaceful));
    }

    static int show(CommandContext<CommandSourceStack> c, ServerPlayer p) {
        return say(c, values(p, SurvivalData.of(p)));
    }

    static int set(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = EntityArgument.getPlayer(c, "player");
        return setValue(c, p, StringArgumentType.getString(c, "value_name"), FloatArgumentType.getFloat(c, "value"));
    }

    static int setValue(CommandContext<CommandSourceStack> c, ServerPlayer p, String name, float v) {
        PlayerSurvival s = SurvivalData.of(p);
        switch (name) {
            case "thirst" -> s.thirst = ThirstRules.clamp(v);
            case "temperature" -> s.body = TemperatureModel.clamp(v);
            case "tiredness" -> s.tiredness = Tiredness.clamp(v);
            default -> {
                c.getSource().sendFailure(Component.literal("unknown value '" + name + "' (thirst, temperature, tiredness)"));
                return 0;
            }
        }
        s.sanitize();
        SurvivalServer.sync(p, s, true);
        return say(c, "set " + name + " -> " + values(p, s));
    }

    static int inspect(CommandContext<CommandSourceStack> c, ServerPlayer p) {
        PlayerSurvival s = SurvivalData.of(p);
        SurvivalConfig cfg = SurvivalServer.config;
        EnvironmentSampler.Sample sample = EnvironmentSampler.sample(p.serverLevel(), p.blockPosition(), p, null, cfg,
                0, SurvivalServer.sitting(p), true);
        describeSample(c, p.blockPosition(), sample, cfg);
        return say(c, values(p, s));
    }

    static int probe(CommandContext<CommandSourceStack> c, BlockPos pos) {
        SurvivalConfig cfg = SurvivalServer.config;
        EnvironmentSampler.Sample sample = EnvironmentSampler.sample(c.getSource().getLevel(), pos, null, null, cfg, 0,
                false, true);
        describeSample(c, pos, sample, cfg);
        return 1;
    }

    static void describeSample(CommandContext<CommandSourceStack> c, BlockPos pos, EnvironmentSampler.Sample sample,
                               SurvivalConfig cfg) {
        TemperatureModel.Inputs in = sample.inputs();
        ServerLevel level = c.getSource().getLevel();
        say(c, String.format(Locale.ROOT,
                "inputs at %s: biome=%s biomeTemp=%.3f y=%d sky=%s night=%s rain=%s heavy=%s wet=%s inWater=%s heat=%d"
                        + " campfire=%s leather=%d metal=%d fireRes=%s active=%s water=%s heatScanReads=%d",
                pos.toShortString(), level.getBiome(pos).unwrapKey().map(k -> k.location().toString()).orElse("?"),
                in.biomeTemperature(), in.y(), in.skyVisible(), in.night(), in.rainingOnPlayer(), in.heavyWeather(),
                in.wet(), in.inWater(), in.heat(), sample.nearCampfire(), in.leatherPieces(), in.metalPieces(),
                in.fireResistance(), in.activeDimension(), Drinking.qualityAt(level, pos).id(), sample.blockReads()));
        TemperatureModel.Breakdown b = TemperatureModel.target(in, cfg);
        say(c, b.describe() + " -> zone if reached: " + TemperatureModel.zone(b.target()).id());
    }

    static FakePlayer fake(CommandContext<CommandSourceStack> c, BlockPos pos, boolean fresh) {
        ServerLevel level = c.getSource().getLevel();
        FakePlayer fake = FakePlayer.get(level, DEBUG_PROFILE);
        fake.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0f, 0f);
        if (fresh) {
            SurvivalData.set(fake, new PlayerSurvival());
            fake.setHealth(fake.getMaxHealth());
        }
        return fake;
    }

    /** Runs the real sample on the fake player for {@code seconds} of simulated time (the world stands still). */
    static int sim(CommandContext<CommandSourceStack> c, boolean fresh) throws CommandSyntaxException {
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(c, "pos");
        int seconds = IntegerArgumentType.getInteger(c, "seconds");
        FakePlayer fake = fake(c, pos, fresh);
        PlayerSurvival s = SurvivalData.of(fake);
        int interval = SurvivalServer.config.sampleInterval();
        int samples = Math.max(1, seconds * 20 / interval);
        int every = Math.max(1, samples / 6);
        say(c, String.format(Locale.ROOT, "sim at %s, %d s (%d samples of %d ticks), difficulty %s, start: thirst=%.2f body=%.2f health=%.1f",
                pos.toShortString(), seconds, samples, interval, c.getSource().getLevel().getDifficulty().getKey(),
                s.thirst, s.body, fake.getHealth()));
        int hits = 0;
        float firstTarget = Float.NaN;
        for (int i = 1; i <= samples; i++) {
            SurvivalServer.Report r = SurvivalServer.sample(fake, interval);
            if (r.result().thirstDamage() > 0 || r.result().temperatureDamage() > 0) {
                hits++;
            }
            if (Float.isNaN(firstTarget) && s.lastBreakdown != null) {
                firstTarget = s.lastBreakdown.target();
            }
            if (i % every == 0 || i == samples) {
                say(c, String.format(Locale.ROOT, "  t=%5ds thirst=%5.2f body=%6.2f E=%6.2f zone=%s health=%.1f",
                        i * interval / 20, s.thirst, s.body, s.lastBreakdown == null ? 0f : s.lastBreakdown.target(),
                        s.zone.id(), fake.getHealth()));
            }
        }
        StringBuilder hints = new StringBuilder();
        for (Hint h : Hint.values()) {
            if ((s.hints & h.bit()) != 0) {
                hints.append(h.id()).append(' ');
            }
        }
        return say(c, String.format(Locale.ROOT, "sim end: damage hits=%d, hints set (in order of the enum): %s",
                hits, hints.toString().trim()));
    }

    static int drink(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(c, "pos");
        FakePlayer fake = fake(c, pos.above(), false);
        Drinking.Result r = Drinking.drinkFromWater(fake, c.getSource().getLevel(), pos);
        if (r == null) {
            c.getSource().sendFailure(Component.literal("no water at " + pos.toShortString()));
            return 0;
        }
        return say(c, String.format(Locale.ROOT, "drink at %s: %s %s water, +%d, thirst %.2f -> %.2f, hunger effect=%s",
                pos.toShortString(), r.source() ? "source" : "flowing", r.quality().id(), r.amount(), r.thirstBefore(),
                r.thirstAfter(), fake.hasEffect(net.minecraft.world.effect.MobEffects.HUNGER)));
    }

    /** Thirst 0 from {@code health}: the vanilla starvation floor of the current difficulty decides where it stops. */
    static int floor(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(c, "pos");
        float health = FloatArgumentType.getFloat(c, "health");
        FakePlayer fake = fake(c, pos, true);
        PlayerSurvival s = SurvivalData.of(fake);
        s.thirst = 0;
        fake.setHealth(health);
        int interval = SurvivalServer.config.sampleInterval();
        int hits = 0;
        int samples = 0;
        for (; samples < 600 && fake.getHealth() > 0; samples++) {
            SurvivalServer.Report r = SurvivalServer.sample(fake, interval);
            s.thirst = 0; // keep it empty; the sim world has no water
            if (r.result().thirstDamage() > 0) {
                hits++;
            }
        }
        String end = fake.getHealth() <= 0 ? "health reached 0 (a real player would die)" : "stopped";
        int result = say(c, String.format(Locale.ROOT,
                "floor: difficulty %s, damage=%s, kill_on_hard=%s, start health %.1f, %d dehydration hits in %d s -> health %.1f, %s",
                c.getSource().getLevel().getDifficulty().getKey(), SurvivalServer.config.damage(),
                SurvivalServer.config.canKillOnHard(), health, hits, samples * interval / 20, fake.getHealth(), end));
        fake.setHealth(fake.getMaxHealth());
        return result;
    }

    static int setFake(CommandContext<CommandSourceStack> c) {
        FakePlayer fake = FakePlayer.get(c.getSource().getLevel(), DEBUG_PROFILE);
        return setValue(c, fake, StringArgumentType.getString(c, "value_name"), FloatArgumentType.getFloat(c, "value"));
    }
}
