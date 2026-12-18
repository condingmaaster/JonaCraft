package io.github.codingjona.jonacraft.wildlife.client;

import io.github.codingjona.jonacraft.wildlife.entity.JonaCraftWildlife;
import io.github.codingjona.jonacraft.wildlife.entity.WildlifeEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.resources.ResourceLocation;

/** Client entrypoint: model layers and renderers. Nothing outside this package touches client classes. */
public final class WildlifeClient implements ClientModInitializer {
    public static final ModelLayerLocation SONGBIRD = layer("songbird");
    public static final ModelLayerLocation DEER = layer("deer");

    @Override
    public void onInitializeClient() {
        EntityModelLayerRegistry.registerModelLayer(SONGBIRD, () -> BirdModel.createLayer(BirdModel.SONGBIRD));
        EntityRendererRegistry.register(WildlifeEntities.SONGBIRD, context -> new BirdRenderer(context, SONGBIRD,
                0.75f, "songbird_robin", "songbird_tit", "songbird_sparrow"));
        EntityModelLayerRegistry.registerModelLayer(DEER, DeerModel::createLayer);
        EntityRendererRegistry.register(WildlifeEntities.DEER, DeerRenderer::new);
    }

    private static ModelLayerLocation layer(String name) {
        return new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(JonaCraftWildlife.MOD_ID, name), "main");
    }
}
