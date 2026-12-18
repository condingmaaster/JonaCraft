package io.github.codingjona.jonacraft.terra.fabric.client;

import io.github.codingjona.jonacraft.terra.fabric.JonaCraftTerra;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.Block;

/** Client-only entry point: textures with transparent pixels need a cutout render layer. */
public final class JonaCraftTerraClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutoutMipped(),
                JonaCraftTerra.leafBlocks().toArray(Block[]::new));
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(),
                JonaCraftTerra.cutoutBlocks().toArray(Block[]::new));
    }
}
