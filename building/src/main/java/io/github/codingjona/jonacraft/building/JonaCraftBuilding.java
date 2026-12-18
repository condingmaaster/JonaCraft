package io.github.codingjona.jonacraft.building;

import io.github.codingjona.jonacraft.building.logic.BuildingConfig;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class JonaCraftBuilding implements ModInitializer {
    public static final String MOD_ID = "jonacraft_building";
    public static final Logger LOG = LoggerFactory.getLogger("JonaCraft Building");

    @Override
    public void onInitialize() {
        LowSupport.config = load(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".properties"));
        LOG.info("[jonacraft_building] low support: {}", LowSupport.config);
    }

    /** Reads the config, writing defaults when it is missing. Never throws. */
    static BuildingConfig load(Path file) {
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, BuildingConfig.DEFAULTS.toFileText(), StandardCharsets.UTF_8);
                return BuildingConfig.DEFAULTS;
            }
            Properties p = new Properties();
            try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                p.load(in);
            }
            return BuildingConfig.parse(p);
        } catch (IOException | RuntimeException e) {
            LOG.warn("[jonacraft_building] could not read {}, using defaults: {}", file, e.toString());
            return BuildingConfig.DEFAULTS;
        }
    }
}
