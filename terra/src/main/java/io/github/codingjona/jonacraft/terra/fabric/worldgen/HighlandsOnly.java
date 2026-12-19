package io.github.codingjona.jonacraft.terra.fabric.worldgen;

import io.github.codingjona.jonacraft.terra.fabric.JonaCraftTerra;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

/**
 * Gate for the code-placed Highlands features. They are appended to every overworld biome (the last entry of
 * their step, so the random seeds of all earlier features keep their index) but do nothing unless the chunk
 * generator uses the {@code jonacraft_terra:highlands} noise settings: vanilla world types generate exactly as
 * before.
 */
public final class HighlandsOnly {
    public static final ResourceKey<NoiseGeneratorSettings> NOISE_SETTINGS =
            ResourceKey.create(Registries.NOISE_SETTINGS, JonaCraftTerra.id("highlands"));

    private HighlandsOnly() {}

    public static boolean applies(ChunkGenerator generator) {
        return generator instanceof NoiseBasedChunkGenerator noise && noise.generatorSettings().is(NOISE_SETTINGS);
    }
}
