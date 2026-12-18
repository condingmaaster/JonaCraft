package io.github.codingjona.jonacraft.core;

import net.fabricmc.api.ModInitializer;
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

    public static CapabilityRegistry capabilities() { return CAPABILITIES; }
    /** Returned scheduler is restricted to its owning server thread. */
    public static Optional<TickScheduler> scheduler() { return Optional.ofNullable(scheduler); }

    /** Per-save state store; absent outside an active world. Modules own data migrations. */
    public static Optional<VersionedStateStore> worldState() { return Optional.ofNullable(worldState); }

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
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            CAPABILITIES.freeze();
            scheduler = new TickScheduler(selected, e -> LOGGER.error("JonaCraft scheduled task failed", e));
            worldState = new VersionedStateStore(server.getWorldPath(LevelResource.ROOT)
                    .resolve("jonacraft"), 1024 * 1024);
            LOGGER.info("JonaCraft Core scheduler started");
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            TickScheduler current = scheduler;
            if (current != null) current.runTick();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            TickScheduler current = scheduler;
            if (current != null) current.clear();
            scheduler = null;
            worldState = null;
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("jonacraft")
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
                        }))));
        LOGGER.info("JonaCraft Core initialized (foundation alpha)");
    }
}

