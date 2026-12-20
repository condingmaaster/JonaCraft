package io.github.codingjona.jonacraft.survival.rules;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.codingjona.jonacraft.survival.logic.Hint;
import io.github.codingjona.jonacraft.survival.logic.HookStatus;
import io.github.codingjona.jonacraft.survival.logic.HookTable;
import io.github.codingjona.jonacraft.survival.logic.PlayerSurvival;
import io.github.codingjona.jonacraft.survival.logic.SurvivalConfig;
import io.github.codingjona.jonacraft.survival.logic.SurvivalStep;
import io.github.codingjona.jonacraft.survival.logic.TemperatureModel;
import io.github.codingjona.jonacraft.survival.logic.ThirstRules;
import io.github.codingjona.jonacraft.survival.logic.Tiredness;
import java.util.Locale;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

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

    public static void register(CommandDispatcher<CommandSourceStack> d, CommandBuildContext registry) {
        d.register(Commands.literal("jcsurvival").requires(s -> s.hasPermission(2))
                .then(Commands.literal("config").executes(c -> say(c, tr("config", "Config: %1$s | drink map entries: %2$s",
                        SurvivalServer.config.describe(), DrinkMap.size()))))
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
                            return say(c, tr("hints.reset", "Hints reset for %s", p.getScoreboardName()));
                        }))))
                .then(Commands.literal("probe").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(c -> probe(c, BlockPosArgument.getLoadedBlockPos(c, "pos")))))
                .then(Commands.literal("hooks").executes(SurvivalCommands::hooks))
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
                        .then(Commands.literal("item").then(Commands.argument("item", ItemArgument.item(registry))
                                .executes(SurvivalCommands::item)))
                        .then(Commands.literal("cauldron").then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(SurvivalCommands::cauldron)))
                        .then(Commands.literal("sprint").executes(SurvivalCommands::sprint))
                        .then(Commands.literal("fake").then(Commands.argument("value_name", StringArgumentType.word())
                                .then(Commands.argument("value", FloatArgumentType.floatArg())
                                        .executes(SurvivalCommands::setFake))))));
    }

    /** Player-visible feedback is a lang key (with the English text as fallback for clients without the lang file). */
    static MutableComponent tr(String key, String english, Object... args) {
        return Component.translatableWithFallback("command.jonacraft_survival." + key, english, args);
    }

    static int say(CommandContext<CommandSourceStack> c, MutableComponent line) {
        c.getSource().sendSuccess(() -> line, false);
        return 1;
    }

    static int fail(CommandContext<CommandSourceStack> c, MutableComponent line) {
        c.getSource().sendFailure(line);
        return 0;
    }

    /** A number as text with a dot, whatever the system locale. */
    static String f(double v, int digits) {
        return String.format(Locale.ROOT, "%." + digits + "f", v);
    }

    static MutableComponent values(ServerPlayer p, PlayerSurvival s) {
        boolean peaceful = p.level().getDifficulty() == Difficulty.PEACEFUL;
        SurvivalConfig cfg = SurvivalServer.config;
        return tr("show", "%1$s: thirst %2$s/20, body %3$s, zone %4$s, wet %5$s ticks, tiredness %6$s, health %7$s,"
                        + " regeneration blocked %8$s, no sprint %9$s, slowed %10$s, mining slowed %11$s, well fed %12$s,"
                        + " meals %13$s, hints %14$s, stamina regen x%15$s, max x%16$s",
                p.getScoreboardName(), f(s.thirst, 2), f(s.body, 2), s.zone.id(), s.wetTicks, f(s.tiredness, 1),
                f(p.getHealth(), 1), s.regenBlocked, s.sprintBlocked, s.slowed, s.miningSlowed, s.wellFed,
                s.meals.meals().size(), Integer.toBinaryString(s.hints),
                f(SurvivalStep.staminaRegenFactor(s, cfg, peaceful), 2),
                f(SurvivalStep.staminaMaxFactor(s, cfg, peaceful), 2));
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
                return fail(c, tr("set.unknown", "Unknown value '%s' (thirst, temperature, tiredness)", name));
            }
        }
        s.sanitize();
        SurvivalServer.sync(p, s, true);
        return say(c, tr("set", "Set %1$s -> %2$s", name, values(p, s)));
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
        say(c, tr("inspect.inputs", "Inputs at %1$s: biome %2$s, biome temperature %3$s, y %4$s, sky visible %5$s,"
                        + " night %6$s, rain %7$s, heavy weather %8$s, wet %9$s, in water %10$s, heat %11$s,"
                        + " campfire %12$s, leather %13$s, metal %14$s, fire resistance %15$s, active %16$s,"
                        + " water %17$s, heat scan reads %18$s",
                pos.toShortString(), level.getBiome(pos).unwrapKey().map(k -> k.location().toString()).orElse("?"),
                f(in.biomeTemperature(), 3), in.y(), in.skyVisible(), in.night(), in.rainingOnPlayer(),
                in.heavyWeather(), in.wet(), in.inWater(), in.heat(), sample.nearCampfire(), in.leatherPieces(),
                in.metalPieces(), in.fireResistance(), in.activeDimension(), Drinking.qualityAt(level, pos).id(),
                sample.blockReads()));
        TemperatureModel.Breakdown b = TemperatureModel.target(in, cfg);
        say(c, tr("inspect.target", "%1$s -> zone when reached: %2$s", b.describe(),
                TemperatureModel.zone(b.target()).id()));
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
        say(c, tr("sim.start", "Sim at %1$s, %2$s s (%3$s samples of %4$s ticks), difficulty %5$s, start: thirst %6$s,"
                        + " body %7$s, health %8$s", pos.toShortString(), seconds, samples, interval,
                c.getSource().getLevel().getDifficulty().getKey(), f(s.thirst, 2), f(s.body, 2),
                f(fake.getHealth(), 1)));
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
                say(c, tr("sim.row", "  t=%1$s s thirst %2$s body %3$s target %4$s zone %5$s health %6$s",
                        i * interval / 20, f(s.thirst, 2), f(s.body, 2),
                        f(s.lastBreakdown == null ? 0f : s.lastBreakdown.target(), 2), s.zone.id(),
                        f(fake.getHealth(), 1)));
            }
        }
        StringBuilder hints = new StringBuilder();
        for (Hint h : Hint.values()) {
            if ((s.hints & h.bit()) != 0) {
                hints.append(h.id()).append(' ');
            }
        }
        return say(c, tr("sim.end", "Sim end: damage hits %1$s, hints set: %2$s", hits, hints.toString().trim()));
    }

    static int drink(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(c, "pos");
        FakePlayer fake = fake(c, pos.above(), false);
        Drinking.Result r = Drinking.drinkFromWater(fake, c.getSource().getLevel(), pos);
        if (r == null) {
            return fail(c, tr("drink.nowater", "No water at %s", pos.toShortString()));
        }
        return say(c, tr("drink.result", "Drink at %1$s: %2$s %3$s water, +%4$s, thirst %5$s -> %6$s, hunger effect %7$s",
                pos.toShortString(), r.source() ? "source" : "flowing", r.quality().id(), r.amount(),
                f(r.thirstBefore(), 2), f(r.thirstAfter(), 2),
                fake.hasEffect(net.minecraft.world.effect.MobEffects.HUNGER)));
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
        MutableComponent end = fake.getHealth() <= 0
                ? tr("floor.dead", "health reached 0 (a real player would die)") : tr("floor.stopped", "stopped");
        int result = say(c, tr("floor", "Floor: difficulty %1$s, damage %2$s, kill on hard %3$s, start health %4$s,"
                        + " %5$s dehydration hits in %6$s s -> health %7$s, %8$s",
                c.getSource().getLevel().getDifficulty().getKey(), SurvivalServer.config.damage(),
                SurvivalServer.config.canKillOnHard(), f(health, 1), hits, samples * interval / 20,
                f(fake.getHealth(), 1), end));
        fake.setHealth(fake.getMaxHealth());
        return result;
    }

    /** Status of every mixin hook and the mechanics currently switched off. */
    static int hooks(CommandContext<CommandSourceStack> c) {
        for (HookTable.Hook h : HookTable.Hook.values()) {
            String verdict = System.getProperty(h.property(), "not judged");
            say(c, tr("hooks.line", "Hook %1$s (%2$s, %3$s): %4$s", h.id, h.target, h.side.name().toLowerCase(Locale.ROOT),
                    verdict));
        }
        return say(c, tr("hooks.off", "Mechanics switched off by missing hooks: %s", HookStatus.off().toString()));
    }

    /** Finishes using an item on the debug fake player (a drink): shows what it did to thirst. */
    static int item(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ItemStack stack = ItemArgument.getItem(c, "item").createItemStack(1, false);
        FakePlayer fake = FakePlayer.get(c.getSource().getLevel(), DEBUG_PROFILE);
        PlayerSurvival s = SurvivalData.of(fake);
        s.thirst = 10f;
        Drinking.onFinishUsing(fake, stack);
        return say(c, tr("debug.item", "Drink %1$s: thirst 10.00 -> %2$s (harmful effect: %3$s)",
                stack.getItem().toString(), f(s.thirst, 2), Drinking.hasHarmfulEffect(stack)));
    }

    /** Sneak + empty hand on a water cauldron with the debug fake player; the thirst is the one set by debug fake. */
    static int cauldron(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(c, "pos");
        ServerLevel level = c.getSource().getLevel();
        FakePlayer fake = fake(c, pos.above(), false);
        fake.setShiftKeyDown(true);
        PlayerSurvival s = SurvivalData.of(fake);
        s.lastDrinkTick = Long.MIN_VALUE / 2;
        BlockState before = level.getBlockState(pos);
        float thirstBefore = s.thirst;
        InteractionResult r = Drinking.onUseBlock(fake, level, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        fake.setShiftKeyDown(false);
        BlockState after = level.getBlockState(pos);
        return say(c, tr("debug.cauldron", "Cauldron at %1$s: result %2$s, block %3$s -> %4$s, thirst %5$s -> %6$s",
                pos.toShortString(), r.toString(), before.toString(), after.toString(), f(thirstBefore, 2),
                f(s.thirst, 2)));
    }

    /** The debug fake player sprints at thirst 2: the server's enforcement must stop it. */
    static int sprint(CommandContext<CommandSourceStack> c) {
        FakePlayer fake = FakePlayer.get(c.getSource().getLevel(), DEBUG_PROFILE);
        PlayerSurvival s = SurvivalData.of(fake);
        s.thirst = ThirstRules.PARCHED;
        SurvivalServer.sample(fake, SurvivalServer.config.sampleInterval());
        fake.setSprinting(true);
        boolean before = fake.isSprinting();
        boolean stopped = SurvivalServer.enforceSprint(fake);
        return say(c, tr("debug.sprint", "Sprint at thirst %1$s: sprinting %2$s -> %3$s (stopped by the server: %4$s)",
                f(s.thirst, 2), before, fake.isSprinting(), stopped));
    }

    static int setFake(CommandContext<CommandSourceStack> c) {
        FakePlayer fake = FakePlayer.get(c.getSource().getLevel(), DEBUG_PROFILE);
        return setValue(c, fake, StringArgumentType.getString(c, "value_name"), FloatArgumentType.getFloat(c, "value"));
    }
}
