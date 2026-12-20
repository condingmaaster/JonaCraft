package io.github.codingjona.jonacraft.furniture.client;

import io.github.codingjona.jonacraft.furniture.JonaCraftFurniture;
import io.github.codingjona.jonacraft.furniture.LampComponents;
import io.github.codingjona.jonacraft.furniture.logic.LampFuel;
import io.github.codingjona.jonacraft.furniture.logic.FurnitureIds;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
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
        registerLampProperties();
        for (String lamp : FurnitureIds.LAMPS) {
            BlockRenderLayerMap.INSTANCE.putBlock(JonaCraftFurniture.BLOCKS.get(lamp), RenderType.translucent());
        }
    }

    /**
     * Item model predicates of the oil lamp (used by the overrides in {@code models/item/oil_lamp.json}): {@code oil}
     * is the visible level 0..3 as thirds; {@code lit} is 1 for a burning lamp in a hand of an entity (and only then, so a
     * lamp lying around, in a frame, on a stand or in an open container shows no flame).
     */
    private static void registerLampProperties() {
        Item lamp = BuiltInRegistries.ITEM.get(JonaCraftFurniture.id(FurnitureIds.OIL_LAMP));
        ItemProperties.register(lamp, JonaCraftFurniture.id("oil"),
                (stack, level, entity, seed) -> LampFuel.level(LampComponents.get(stack).fuel()) / (float) LampFuel.LEVELS);
        ItemProperties.register(lamp, JonaCraftFurniture.id("lit"),
                (stack, level, entity, seed) -> entity != null && LampComponents.get(stack).lit()
                        && (entity.getMainHandItem() == stack || entity.getOffhandItem() == stack) ? 1f : 0f);
    }
}
