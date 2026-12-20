package io.github.codingjona.jonacraft.combat;

import io.github.codingjona.jonacraft.combat.logic.CombatConfig;
import io.github.codingjona.jonacraft.combat.logic.MoveCatalog;
import io.github.codingjona.jonacraft.combat.net.CombatPayloads;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Common entrypoint: config, payload types, server handlers and events. Client code lives in {@code client/}. */
public final class JonaCraftCombat implements ModInitializer {
    public static final String MOD_ID = "jonacraft_combat";
    public static final Logger LOG = LoggerFactory.getLogger("JonaCraft Combat");
    private static volatile CombatConfig config = CombatConfig.DEFAULTS;

    /** Effective config (client switches are read from here too). */
    public static CombatConfig config() {
        return config;
    }

    @Override
    public void onInitialize() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".properties");
        Properties raw = readOrCreate(file);
        config = CombatConfig.parse(raw);
        CombatSettings.publish();
        MoveCatalog catalog = MoveCatalog.parse(MoveCatalog.bundledDefaults(), raw);
        CombatServer.configure(config, catalog);
        CombatPayloads.register();
        CombatSounds.register();
        if (FabricLoader.getInstance().isModLoaded(WildlifeBridge.WILDLIFE_MOD_ID)) {
            CombatServer.wildlife = WildlifeBridge.resolve(JonaCraftCombat.class.getClassLoader(),
                    WildlifeBridge.RUNTIME_CLASS, msg -> LOG.warn("[jonacraft_combat] {}", msg));
        }

        // Every mod has registered its capabilities by the time the server has started.
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            CombatServer.stamina = FabricLoader.getInstance().isModLoaded(StaminaBridge.CORE_MOD_ID)
                    ? StaminaBridge.resolve(JonaCraftCombat.class.getClassLoader(), StaminaBridge.MODIFIER_CLASS,
                            StaminaBridge.CORE_CLASS, msg -> LOG.info("[jonacraft_combat] {}", msg))
                    : StaminaBridge.OFF;
            LOG.info("[jonacraft_combat] stamina bridge {}", CombatServer.stamina.enabled() ? "on" : "off");
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> CombatServer.stamina = StaminaBridge.OFF);
        ServerPlayNetworking.registerGlobalReceiver(CombatPayloads.MoveRequest.TYPE,
                (payload, context) -> CombatServer.handle(context.player(), payload));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            CombatServer.tick(server);
            Reactions.tick(server);
            CombatDebug.tick(server);
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> Reactions.onLoad(entity));
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> Reactions.onUnload(entity));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            Reactions.releaseAll();
            CombatServer.clearAll();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            Reactions.releaseAll();
            CombatServer.clearAll();
        });
        EntityTrackingEvents.START_TRACKING.register((entity, player) -> Reactions.onStartTracking(entity, player));
        ServerLivingEntityEvents.ALLOW_DAMAGE.register(CombatServer::allowDamage);
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
                CombatServer.onAttack(player, level, hand, entity));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            CombatServer.forget(oldPlayer);
            CombatServer.reset(newPlayer);
        });
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, from, to) -> CombatServer.reset(player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> CombatServer.forget(handler.getPlayer()));
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> CombatDebug.register(dispatcher));

        LOG.info("[jonacraft_combat] enabled={} moves={} stamina max={} regen={}/t delay={} pvp={}",
                config.enabled(), config.enabledMoves(), config.staminaMax(), config.regenPerTick(),
                config.regenDelay(), config.pvp());
        LOG.info("[jonacraft_combat] wildlife bridge {}", CombatServer.wildlife.enabled() ? "on" : "off");
    }

    /** Reads the config, writing defaults when it is missing. Never throws. */
    static Properties readOrCreate(Path file) {
        Properties p = new Properties();
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, CombatConfig.DEFAULTS.toFileText(), StandardCharsets.UTF_8);
                return p;
            }
            try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                p.load(in);
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("[jonacraft_combat] could not read {}, using defaults: {}", file, e.toString());
            return new Properties();
        }
        return p;
    }
}
