package io.github.codingjona.jonacraft.terra.fabric.client;

import io.github.codingjona.jonacraft.terra.fabric.JonaCraftTerra;
import net.fabricmc.api.ClientModInitializer;
import io.github.codingjona.jonacraft.terra.TerraIds;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.ResourcePackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.Block;

/**
 * Client-only entry point: textures with transparent pixels need a cutout render layer, and the optional
 * sign resource pack is offered to the player.
 */
public final class JonaCraftTerraClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutoutMipped(),
                JonaCraftTerra.leafBlocks().toArray(Block[]::new));
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(),
                JonaCraftTerra.cutoutBlocks().toArray(Block[]::new));

        // Vanilla sign textures in our style: a built-in pack, on by default, listed under Options > Resource
        // Packs where it can be moved to the left to switch it off. Registered on the client only; a
        // dedicated server has no use for textures.
        boolean registered = FabricLoader.getInstance().getModContainer(JonaCraftTerra.MOD_ID)
                .map(mod -> ResourceManagerHelper.registerBuiltinResourcePack(JonaCraftTerra.id(TerraIds.SIGN_PACK),
                        mod, Component.translatable(TerraIds.SIGN_PACK_NAME_KEY),
                        ResourcePackActivationType.DEFAULT_ENABLED))
                .orElse(false);
        if (!registered) JonaCraftTerra.LOGGER.warn("Built-in resource pack {} was not found", TerraIds.SIGN_PACK);
    }
}
