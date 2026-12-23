package io.github.codingjona.jonacraft.survival.rules;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.Level;

/** Season shift of the biome temperature from Core's seasons; 0 when Core is not installed. */
final class SeasonBridge {
    private static final boolean CORE = FabricLoader.getInstance().isModLoaded("jonacraft_core");

    private SeasonBridge() {}

    static float temperatureOffset(Level level) {
        return CORE ? CoreSeasons.offset(level) : 0f;
    }

    /** The only class here that names a Core class; never loaded without Core. */
    private static final class CoreSeasons {
        static float offset(Level level) {
            return io.github.codingjona.jonacraft.core.SeasonClock.temperatureOffset(level);
        }
    }
}
