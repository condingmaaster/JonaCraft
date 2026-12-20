package io.github.codingjona.jonacraft.visuals.client;

import io.github.codingjona.jonacraft.visuals.logic.VisualsConfig;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Client entrypoint: reads config/jonacraft_visuals.properties once and hands it to the render hooks. */
public final class JonaCraftVisualsClient implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("jonacraft_visuals");

    @Override
    public void onInitializeClient() {
        VisualsConfig.Loaded loaded = VisualsConfig.loadReport(FabricLoader.getInstance().getConfigDir().resolve(VisualsConfig.FILE_NAME));
        VisualsConfig config = loaded.config();
        if (loaded.migrated()) {
            LOGGER.info("JonaCraft Visuals: config upgraded to format {} (values unchanged, file rewritten)",
                    VisualsConfig.FORMAT);
        }
        VisualsHooks.configure(config);
        VisualsSettings.publish();
        LOGGER.info("JonaCraft Visuals: enabled={}, held items active={} (scale {}, offset {}, ids {}), fire overlay active={} (height {}, opacity {}), pass-through plants active={}",
                config.enabled(), config.heldItemsActive(), config.heldItemsScale(), config.heldItemsOffsetY(), config.heldItemIds(),
                config.fireOverlayActive(), config.fireOverlayHeight(), config.fireOverlayOpacity(), config.passThroughPlantsActive());
    }
}
