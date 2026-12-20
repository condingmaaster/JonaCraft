package io.github.codingjona.jonacraft.terra.fabric.worldgen;

import io.github.codingjona.jonacraft.terra.TerraIds;
import io.github.codingjona.jonacraft.terra.fabric.JonaCraftTerra;
import io.github.codingjona.jonacraft.terra.fabric.TerraMixinPlugin;
import java.util.Collection;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/**
 * Code side of the Highlands streams and crystal grottos: the two feature types, the streams' placement in every
 * overworld biome (inert outside Highlands worlds, see {@link HighlandsOnly}; the grottos are placed by
 * {@link AfterCarvers}) and the debug command.
 */
public final class TerraWorldgen {
    private TerraWorldgen() {}

    /**
     * @param crystals the citrine clusters, smallest first (debug command)
     * @param pebbles  river pebbles and @param sedge sedge, placed on stream banks
     */
    public static void register(Collection<Block> crystals, Block pebbles, Block sedge) {
        Registry.register(BuiltInRegistries.FEATURE, JonaCraftTerra.id(TerraIds.STREAM_FEATURE_TYPE),
                new MountainStreamFeature(pebbles, sedge));
        Registry.register(BuiltInRegistries.FEATURE, JonaCraftTerra.id(TerraIds.CRYSTAL_FEATURE_TYPE),
                new CaveCrystalFeature());
        // Appended as the last entry of its step in every overworld biome: the feature seeds of all earlier
        // features keep their index, so worlds of other types generate exactly as without this module.
        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.FLUID_SPRINGS,
                placed(TerraIds.STREAM_FEATURE));
        // The citrine grottos are in no decoration step: AfterCarvers places the placed-feature tag
        // jonacraft_terra:after_carvers right after each chunk's carvers (see CrystalGrotto for why).
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            // By now the spawn chunks have gone through their carvers, so the hook check has run.
            if (!"applied".equals(System.getProperty(TerraMixinPlugin.HOOK_PROPERTY))) {
                JonaCraftTerra.LOGGER.warn("Citrine grotto hook is not active ({}): no citrine grottos in this"
                        + " world; see the mixin warning above", System.getProperty(TerraMixinPlugin.HOOK_PROPERTY,
                        "target class never transformed"));
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            StreamCache.clear();
            AfterCarvers.resetWarnings();
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                TerraDebugCommand.register(dispatcher, crystals));
    }

    private static ResourceKey<PlacedFeature> placed(String path) {
        return ResourceKey.create(Registries.PLACED_FEATURE, JonaCraftTerra.id(path));
    }
}
