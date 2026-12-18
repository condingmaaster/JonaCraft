package io.github.codingjona.jonacraft.terra.fabric;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fabric entry point of the Terra module. The biome and the preview world preset are pure data
 * (see {@code data/jonacraft_terra/worldgen}); this class registers nothing and never touches a world.
 */
public final class JonaCraftTerra implements ModInitializer {
    public static final String MOD_ID = "jonacraft_terra";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override public void onInitialize() {
        LOGGER.info("JonaCraft Terra loaded: data-driven biome {}:maple_wood and its preview world preset are available", MOD_ID);
    }
}
