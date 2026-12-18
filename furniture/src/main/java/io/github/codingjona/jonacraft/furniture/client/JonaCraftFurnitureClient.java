package io.github.codingjona.jonacraft.furniture.client;

import io.github.codingjona.jonacraft.furniture.JonaCraftFurniture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.NoopRenderer;

/** Client entrypoint: the seat helper entity needs a renderer, and it is one that draws nothing. */
public final class JonaCraftFurnitureClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(JonaCraftFurniture.SEAT, NoopRenderer::new);
    }
}
