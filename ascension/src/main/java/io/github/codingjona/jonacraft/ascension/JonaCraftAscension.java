package io.github.codingjona.jonacraft.ascension;

import io.github.codingjona.jonacraft.ascension.rules.AscensionServer;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class JonaCraftAscension implements ModInitializer {
    public static final String MOD_ID = "jonacraft_ascension";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override public void onInitialize() {
        AscensionServer.register();
        LOGGER.info("JonaCraft Ascension initialized (gathering, farming, combat)");
    }
}
