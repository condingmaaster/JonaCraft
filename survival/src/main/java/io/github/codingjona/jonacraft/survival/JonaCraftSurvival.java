package io.github.codingjona.jonacraft.survival;

import io.github.codingjona.jonacraft.survival.logic.PlayerSurvival;
import io.github.codingjona.jonacraft.survival.logic.SurvivalConfig;
import io.github.codingjona.jonacraft.survival.net.SurvivalPayloads;
import io.github.codingjona.jonacraft.survival.rules.CoreStaminaHook;
import io.github.codingjona.jonacraft.survival.rules.DrinkMap;
import io.github.codingjona.jonacraft.survival.rules.Drinking;
import io.github.codingjona.jonacraft.survival.rules.EnvironmentSampler;
import io.github.codingjona.jonacraft.survival.rules.SurvivalCommands;
import io.github.codingjona.jonacraft.survival.rules.SurvivalData;
import io.github.codingjona.jonacraft.survival.rules.SurvivalServer;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.packs.PackType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Common entrypoint: config, player data, server hooks and commands. Client code lives in {@code client/}. */
public final class JonaCraftSurvival implements ModInitializer {
    public static final String MOD_ID = "jonacraft_survival";
    public static final String FILE = MOD_ID + ".properties";
    public static final Logger LOG = LoggerFactory.getLogger("JonaCraft Survival");

    @Override
    public void onInitialize() {
        // Registrations that carry no behaviour: kept even with the master switch off, so client and server agree
        // on payload types and saved player data survives a period with the module switched off.
        SurvivalPayloads.register();
        SurvivalData.register();
        SurvivalConfig cfg = loadConfig();
        SurvivalSettings.publish();
        SurvivalServer.config = cfg;
        if (cfg.presetWarning() != null) {
            LOG.warn("[jonacraft_survival] {}", cfg.presetWarning());
        }
        if (!cfg.enabled()) {
            LOG.info("[jonacraft_survival] master switch off (enabled=false): no tick handler, no hooks, no commands,"
                    + " no HUD, no effects");
            return;
        }
        // Judge the mixin hooks once the server starts: a missing hook switches its mechanic off with one log line.
        ServerLifecycleEvents.SERVER_STARTING.register(server -> HookCheck.verify(false));
        ServerTickEvents.END_SERVER_TICK.register(SurvivalServer::tick);
        ServerPlayNetworking.registerGlobalReceiver(SurvivalPayloads.DrinkRequest.TYPE,
                (payload, context) -> Drinking.onRequest(context.player()));
        UseBlockCallback.EVENT.register(Drinking::onUseBlock);
        net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register(Drinking::onUseItem);
        ServerPlayerEvents.AFTER_RESPAWN.register(SurvivalServer::afterRespawn);
        // A night slept through (the server skipped to morning) fully rests the player; being woken early does not.
        net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents.STOP_SLEEPING.register((entity, bedPos) -> {
            if (entity instanceof net.minecraft.server.level.ServerPlayer p && SurvivalServer.config.restOn()
                    && Math.floorMod(p.level().getDayTime(), 24000L) < 1000L) {
                PlayerSurvival s = SurvivalData.of(p);
                s.tiredness = 0f;
                SurvivalServer.sync(p, s, true);
            }
        });
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, from, to) ->
                SurvivalServer.sync(player, SurvivalData.of(player), true));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            PlayerSurvival s = SurvivalData.of(handler.getPlayer());
            s.sanitize();
            SurvivalServer.sync(handler.getPlayer(), s, true);
        });
        ResourceManagerHelper.get(PackType.SERVER_DATA).registerReloadListener(new DrinkMap());
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> SurvivalCommands.register(dispatcher, registry));
        String bridge = "off (rest.stamina_bridge=false)";
        if (cfg.staminaBridge()) {
            if (FabricLoader.getInstance().isModLoaded("jonacraft_core")) {
                try {
                    CoreStaminaHook.register();
                    bridge = "offered through Core (jonacraft:player_stamina_modifier v1)";
                } catch (RuntimeException | LinkageError e) {
                    bridge = "failed: " + e;
                    LOG.warn("[jonacraft_survival] stamina capability not registered: {}", e.toString());
                }
            } else {
                bridge = "off (jonacraft_core not installed)";
            }
        }
        LOG.info("[jonacraft_survival] {}", cfg.describe());
        LOG.info("[jonacraft_survival] per sample and player: 1 biome lookup, 2 sky-light reads, 1 heightmap read,"
                + " 2 fluid reads, 4 armour slots; heat scan at most {} block reads every {} ticks, only when cold or"
                + " sitting. Stamina modifier: {}", EnvironmentSampler.SCAN_READS, EnvironmentSampler.HEAT_SCAN_TICKS,
                bridge);
    }

    /** Reads the config, writing the default file when it is missing. Never throws. */
    public static SurvivalConfig loadConfig() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve(FILE);
        Properties p = new Properties();
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, SurvivalConfig.defaultFileText(), StandardCharsets.UTF_8);
            } else {
                try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    p.load(in);
                }
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("[jonacraft_survival] could not read {}, using defaults: {}", file, e.toString());
            p = new Properties();
        }
        return SurvivalConfig.parse(p);
    }
}
