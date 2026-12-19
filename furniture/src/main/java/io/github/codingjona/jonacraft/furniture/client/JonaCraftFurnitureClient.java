package io.github.codingjona.jonacraft.furniture.client;

import io.github.codingjona.jonacraft.furniture.JonaCraftFurniture;
import io.github.codingjona.jonacraft.furniture.logic.FurnitureIds;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.NoopRenderer;

/**
 * Client entrypoint: an invisible renderer for the seat helper, the item display of shelf units and wall shelves, the
 * full-bright flame of lit oil lamps, and the translucent layer for the oil lamps' glass.
 */
public final class JonaCraftFurnitureClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(JonaCraftFurniture.SEAT, NoopRenderer::new);
        BlockEntityRendererRegistry.register(JonaCraftFurniture.STORAGE, ShelfUnitRenderer::new);
        BlockEntityRendererRegistry.register(JonaCraftFurniture.OIL_LAMP, OilLampFlameRenderer::new);
        for (String lamp : FurnitureIds.LAMPS) {
            BlockRenderLayerMap.INSTANCE.putBlock(JonaCraftFurniture.BLOCKS.get(lamp), RenderType.translucent());
        }
    }
}
