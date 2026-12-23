package io.github.codingjona.jonacraft.core;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Optional;

public final class JonaCraftCore implements ModInitializer {
    public static final String MOD_ID = "jonacraft_core";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final CapabilityRegistry CAPABILITIES = new CapabilityRegistry();
    private static volatile TickScheduler scheduler;
    private static volatile VersionedStateStore worldState;
    private static volatile PerformanceProfile profile = PerformanceProfile.BALANCED;

    public static CapabilityRegistry capabilities() { return CAPABILITIES; }
    /** Returned scheduler is restricted to its owning server thread. */
    public static Optional<TickScheduler> scheduler() { return Optional.ofNullable(scheduler); }

    /** Per-save state store; absent outside an active world. Modules own data migrations. */
    public static Optional<VersionedStateStore> worldState() { return Optional.ofNullable(worldState); }

    /** Profile from {@code core.properties}; also published as a string under {@link PerformanceProfile#SHARE_KEY}. */
    public static PerformanceProfile profile() { return profile; }

    @Override public void onInitialize() {
        CoreCreativeTab.register();
        CoreConfig config;
        try {
            config = CoreConfig.load(FabricLoader.getInstance().getConfigDir()
                    .resolve("jonacraft").resolve("core.properties"));
        } catch (IOException | IllegalArgumentException exception) {
            LOGGER.warn("Could not load JonaCraft Core config; using safe defaults without rewriting it", exception);
            config = CoreConfig.defaults();
        }
        final CoreConfig selected = config;
        profile = selected.profile();
        if (selected.profileWarning() != null) LOGGER.warn("JonaCraft Core: {}", selected.profileWarning());
        LOGGER.info("JonaCraft perf hooks {}", PerfHooks.enabled() ? "loaded (/jonacraft perf available)"
                : "not loaded (default; " + PerfHooks.CONFIG_KEY + "=true in core.properties to measure)");
        // Modules without a compile dependency on Core read the profile from Fabric's object share.
        FabricLoader.getInstance().getObjectShare().put(PerformanceProfile.SHARE_KEY, profile.id());
        LOGGER.info("JonaCraft performance profile: {}", profile.id());
        CoreSettings.publish();
        SeasonClock.configure(SeasonsConfig.load(FabricLoader.getInstance().getConfigDir()
                .resolve("jonacraft").resolve("seasons.properties")));
        LOGGER.info("JonaCraft seasons: {}, {} days per season", SeasonClock.config().enabled() ? "on" : "off",
                SeasonClock.config().daysPerSeason());
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            CAPABILITIES.freeze();
            scheduler = new TickScheduler(selected, e -> LOGGER.error("JonaCraft scheduled task failed", e));
            worldState = new VersionedStateStore(server.getWorldPath(LevelResource.ROOT)
                    .resolve("jonacraft"), 1024 * 1024);
            LOGGER.info("JonaCraft Core scheduler started");
        });
        ServerTickEvents.START_SERVER_TICK.register(server -> PerfProbe.startTick());
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            TickScheduler current = scheduler;
            if (current != null) current.runTick();
            PerfProbe.endTick();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            TickScheduler current = scheduler;
            if (current != null) current.clear();
            PerfProbe.stop();
            scheduler = null;
            worldState = null;
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> GuideBook.giveOnce(handler.getPlayer()));
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("jonacraft")
                        .then(Commands.literal("season").executes(context -> {
                            var level = context.getSource().getLevel();
                            if (!SeasonClock.active(level)) {
                                context.getSource().sendSuccess(() -> Component.translatable("jonacraft_core.season.off"), false);
                                return 1;
                            }
                            var seasons = SeasonClock.config();
                            long time = level.getDayTime();
                            Component name = Component.translatable("jonacraft_core.season."
                                    + Seasons.season(time, seasons.daysPerSeason()).name().toLowerCase(java.util.Locale.ROOT));
                            context.getSource().sendSuccess(() -> Component.translatable("jonacraft_core.season.now", name,
                                    Seasons.dayInSeason(time, seasons.daysPerSeason()), seasons.daysPerSeason()), false);
                            return 1;
                        }))
                        .then(Commands.literal("guide").executes(context -> {
                            GuideBook.give(context.getSource().getPlayerOrException());
                            return 1;
                        }))
                        .then(Commands.literal("diagnostics").executes(context -> {
                            var current = scheduler();
                            if (current.isEmpty()) {
                                context.getSource().sendFailure(Component.literal("No active JonaCraft world session"));
                                return 0;
                            }
                            for (String line : CoreDiagnostics.describe(current.orElseThrow())) {
                                context.getSource().sendSuccess(() -> Component.literal(line), false);
                            }
                            return 1;
                        }))
                        .then(Commands.literal("profile").executes(context -> {
                            context.getSource().sendSuccess(() -> Component.literal("JonaCraft performance profile: "
                                    + profile.id() + " (config/jonacraft/core.properties, key profile)"), false);
                            return 1;
                        }))
                        .then(Commands.literal("perf").requires(source -> source.hasPermission(2))
                                .then(Commands.literal("start").executes(context -> {
                                    if (!PerfHooks.enabled()) {
                                        context.getSource().sendFailure(Component.literal(PerfHooks.HOW_TO_ENABLE));
                                        LOGGER.info("perf: {}", PerfHooks.HOW_TO_ENABLE);
                                        return 0;
                                    }
                                    PerfProbe.start();
                                    context.getSource().sendSuccess(() -> Component.literal(
                                            "JonaCraft perf: counters reset, measuring"), true);
                                    return 1;
                                }))
                                .then(Commands.literal("stop").executes(context -> {
                                    PerfProbe.stop();
                                    context.getSource().sendSuccess(() -> Component.literal(
                                            "JonaCraft perf: stopped (report still readable)"), true);
                                    return 1;
                                }))
                                .then(Commands.literal("digest")
                                        .then(Commands.argument("x1", IntegerArgumentType.integer())
                                        .then(Commands.argument("z1", IntegerArgumentType.integer())
                                        .then(Commands.argument("x2", IntegerArgumentType.integer())
                                        .then(Commands.argument("z2", IntegerArgumentType.integer())
                                                .executes(context -> digest(context, false))
                                                .then(Commands.literal("detail")
                                                        .executes(context -> digest(context, true))))))))
                                .then(Commands.literal("report").executes(context -> {
                                    if (!PerfHooks.enabled()) {
                                        context.getSource().sendFailure(Component.literal(PerfHooks.HOW_TO_ENABLE));
                                        LOGGER.info("perf: {}", PerfHooks.HOW_TO_ENABLE);
                                        return 0;
                                    }
                                    for (String line : PerfProbe.ledger().describe()) {
                                        LOGGER.info(line);
                                        context.getSource().sendSuccess(() -> Component.literal(line), false);
                                    }
                                    return 1;
                                })))));
        LOGGER.info("JonaCraft Core initialized (foundation alpha)");
    }

    /** {@code /jonacraft perf digest}: block hash of loaded chunks; "detail" also writes per-chunk block counts. */
    private static int digest(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack>
                                      context, boolean detailed) {
        var source = context.getSource();
        java.util.List<String> detail = detailed ? new java.util.ArrayList<>() : null;
        try {
            var r = BlockDigest.of(source.getLevel(), IntegerArgumentType.getInteger(context, "x1"),
                    IntegerArgumentType.getInteger(context, "z1"), IntegerArgumentType.getInteger(context, "x2"),
                    IntegerArgumentType.getInteger(context, "z2"), detail);
            String line = String.format("perf digest: %016x chunks=%d missing=%d blocks=%d",
                    r.hash(), r.chunks(), r.missing(), r.blocks());
            LOGGER.info(line);
            source.sendSuccess(() -> Component.literal(line), false);
            if (detail != null) {
                java.nio.file.Path file = source.getServer().getWorldPath(LevelResource.ROOT)
                        .resolve("jonacraft").resolve(String.format("perf-digest-%016x.txt", r.hash()));
                java.nio.file.Files.createDirectories(file.getParent());
                java.nio.file.Files.write(file, detail, java.nio.charset.StandardCharsets.UTF_8);
                LOGGER.info("perf digest detail: {}", file);
                source.sendSuccess(() -> Component.literal("perf digest detail: " + file), false);
            }
            return 1;
        } catch (IllegalArgumentException | IOException e) {
            source.sendFailure(Component.literal(String.valueOf(e.getMessage())));
            return 0;
        }
    }
}

