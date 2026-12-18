package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.ConfigLogic;
import io.github.codingjona.jonacraft.wildlife.NoiseBuffer;
import io.github.codingjona.jonacraft.wildlife.PathBudget;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Server-thread shared state of the wildlife mod: path budget, per-level noise buffers and the config. */
public final class WildlifeRuntime {
    private static final Logger LOGGER = LoggerFactory.getLogger(JonaCraftWildlife.MOD_ID);
    private static final Map<ResourceKey<Level>, NoiseBuffer> NOISE = new HashMap<>();
    private static PathBudget budget = new PathBudget(PathBudget.DEFAULT_PER_TICK);
    private static boolean zombies = true;
    private static boolean skeletons = true;
    private static boolean hearing = true;
    private static boolean roam = true;

    private WildlifeRuntime() {}

    public static PathBudget budget() { return budget; }
    public static boolean zombiesEnabled() { return zombies; }
    public static boolean skeletonsEnabled() { return skeletons; }
    public static boolean hearingEnabled() { return hearing; }
    public static boolean roamEnabled() { return roam; }

    /**
     * Public entry point for anything that wants animals and monsters to hear something: posts a noise at a
     * position. {@code range} is the distance in blocks at which it fades out. Server thread only.
     */
    public static void postNoise(ServerLevel level, double x, double y, double z, float range,
                                 NoiseBuffer.Source source, UUID sourceId) {
        noise(level).post(new NoiseBuffer.Noise(x, y, z, range, source, sourceId, level.getGameTime()));
    }

    public static NoiseBuffer noise(ServerLevel level) {
        return NOISE.computeIfAbsent(level.dimension(), key -> new NoiseBuffer());
    }

    static void reset() {
        NOISE.clear();
        budget = new PathBudget(PathBudget.DEFAULT_PER_TICK);
    }

    /** Reads the switches; writes the default file when none exists. Never throws. */
    static void loadConfig() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve(JonaCraftWildlife.MOD_ID + ".properties");
        Properties properties = new Properties();
        try {
            if (Files.notExists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, ConfigLogic.defaults(), StandardCharsets.UTF_8);
            }
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                properties.load(reader);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Wildlife config {} could not be read, using defaults: {}", file, e.toString());
            properties = new Properties();
        }
        zombies = ConfigLogic.monster(properties, ConfigLogic.ZOMBIE);
        skeletons = ConfigLogic.monster(properties, ConfigLogic.SKELETON);
        hearing = ConfigLogic.monster(properties, ConfigLogic.HEARING);
        roam = ConfigLogic.monster(properties, ConfigLogic.ROAM);
        LOGGER.info("Wildlife config: monsters.zombie={} monsters.skeleton={} monsters.hearing={} monsters.roam={}",
                zombies, skeletons, hearing, roam);
    }
}
