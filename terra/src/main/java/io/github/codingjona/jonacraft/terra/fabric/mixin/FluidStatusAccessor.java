package io.github.codingjona.jonacraft.terra.fabric.mixin;

import net.minecraft.world.level.levelgen.Aquifer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads the fluid level of an aquifer fluid status (package-private in vanilla) for {@link NoiseBasedAquiferMixin}. */
@Mixin(Aquifer.FluidStatus.class)
public interface FluidStatusAccessor {
    @Accessor("fluidLevel")
    int jonacraftTerra$fluidLevel();
}
