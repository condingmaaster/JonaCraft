package io.github.codingjona.jonacraft.survival.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Vanilla's cached, height-adjusted biome temperature (private in 1.21.1). */
@Mixin(Biome.class)
public interface BiomeAccessor {
    @Invoker("getTemperature")
    float jonacraftSurvival$temperature(BlockPos pos);
}
