package io.github.codingjona.jonacraft.building;

import io.github.codingjona.jonacraft.building.flush.FlushFloor;
import io.github.codingjona.jonacraft.building.logic.BuildingConfig;
import io.github.codingjona.jonacraft.building.logic.FlushRules;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class JonaCraftBuilding implements ModInitializer {
    public static final String MOD_ID = "jonacraft_building";
    public static final Logger LOG = LoggerFactory.getLogger("JonaCraft Building");

    @Override
    public void onInitialize() {
        Properties p = load(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".properties"));
        LowSupport.config = BuildingConfig.parse(p);
        LowSupport.clearCache();
        BuildingSettings.publish();
        FlushFloor.config = FlushRules.Config.parse(p);
        // Seat offsets depend on the object/never-support tags: drop them whenever tags are (re)loaded or synced.
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> LowSupport.clearCache());
        LOG.info("[jonacraft_building] low support: {}", LowSupport.config);
        LOG.info("[jonacraft_building] flush floor: {}", FlushFloor.config);
        FlushFloor.register();
    }

    /** Reads the config, writing defaults when it is missing. Never throws; an unreadable file gives defaults. */
    static Properties load(Path file) {
        Properties p = new Properties();
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, BuildingConfig.DEFAULTS.toFileText() + FlushRules.Config.DEFAULTS.toFileText(),
                        StandardCharsets.UTF_8);
                return p;
            }
            try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                p.load(in);
            }
            return p;
        } catch (IOException | RuntimeException e) {
            LOG.warn("[jonacraft_building] could not read {}, using defaults: {}", file, e.toString());
            return new Properties();
        }
    }
}
