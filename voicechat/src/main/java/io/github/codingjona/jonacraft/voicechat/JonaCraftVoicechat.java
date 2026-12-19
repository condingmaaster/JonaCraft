package io.github.codingjona.jonacraft.voicechat;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry point of the bridge mod. Deliberately references no Simple Voice Chat class: the plugin class is named
 * only in fabric.mod.json under the "voicechat" entrypoint, which nothing asks for when that mod is absent.
 */
public final class JonaCraftVoicechat implements ModInitializer {
    public static final String MOD_ID = "jonacraft_voicechat";
    public static final String VOICECHAT_MOD_ID = "voicechat";
    static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        VoiceBridge.config(loadConfig());
        ServerLifecycleEvents.SERVER_STARTED.register(VoiceBridge::serverStarted);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> VoiceBridge.serverStopped());
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                VoiceBridge.forget(handler.getPlayer().getUUID()));
        VoiceConfig config = VoiceBridge.config();
        if (FabricLoader.getInstance().isModLoaded(VOICECHAT_MOD_ID)) {
            LOGGER.info("Simple Voice Chat found: voice loudness will be posted as wildlife noise "
                    + "(enabled={} min_range={} max_range={} ignore_creative={})", config.enabled(),
                    config.minRange(), config.maxRange(), config.ignoreCreative());
        } else {
            LOGGER.info("Simple Voice Chat is not installed: the voice bridge stays inactive");
        }
    }

    /** Reads the config; writes the default file when none exists. Never throws. */
    private static VoiceConfig loadConfig() {
        Properties properties = new Properties();
        Path file = null;
        try {
            file = FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".properties");
            if (Files.notExists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, VoiceConfig.defaults(), StandardCharsets.UTF_8);
            }
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                properties.load(reader);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Voice bridge config {} could not be read, using defaults: {}", file, e.toString());
            properties = new Properties();
        }
        return VoiceConfig.from(properties);
    }
}
