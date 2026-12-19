package io.github.codingjona.jonacraft.furniture.client;

import io.github.codingjona.jonacraft.furniture.JonaCraftFurniture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.NoopRenderer;

/** Client entrypoint: an invisible renderer for the seat helper and the item display of shelf units and wall shelves. */
public final class JonaCraftFurnitureClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(JonaCraftFurniture.SEAT, NoopRenderer::new);
        BlockEntityRendererRegistry.register(JonaCraftFurniture.STORAGE, ShelfUnitRenderer::new);
    }
}
