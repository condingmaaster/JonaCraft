package io.github.codingjona.jonacraft.wildlife.client;

import io.github.codingjona.jonacraft.wildlife.entity.BirdEntity;
import io.github.codingjona.jonacraft.wildlife.entity.BirdKind;
import io.github.codingjona.jonacraft.wildlife.entity.JonaCraftWildlife;
import io.github.codingjona.jonacraft.wildlife.entity.WildlifeEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/** Client entrypoint: model layers and renderers. Nothing outside this package touches client classes. */
public final class WildlifeClient implements ClientModInitializer {
    public static final ModelLayerLocation SONGBIRD = layer("songbird");
    public static final ModelLayerLocation WOODPECKER = layer("woodpecker");
    public static final ModelLayerLocation OWL = layer("owl");
    public static final ModelLayerLocation RAVEN = layer("raven");
    public static final ModelLayerLocation DEER = layer("deer");
    public static final ModelLayerLocation DEER_FAWN = layer("deer_fawn");

    /** Render scale per species: model pixels are shared, the real sizes differ. */
    public static final float SONGBIRD_SCALE = 0.75f;
    public static final float WOODPECKER_SCALE = 0.85f;
    public static final float OWL_SCALE = 1.0f;
    public static final float RAVEN_SCALE = 1.0f;

    @Override
    public void onInitializeClient() {
        bird(WildlifeEntities.SONGBIRD, SONGBIRD, BirdKind.SONGBIRD, SONGBIRD_SCALE, null,
                "songbird_robin", "songbird_tit", "songbird_sparrow");
        bird(WildlifeEntities.WOODPECKER, WOODPECKER, BirdKind.WOODPECKER, WOODPECKER_SCALE, null, "woodpecker");
        bird(WildlifeEntities.OWL, OWL, BirdKind.OWL, OWL_SCALE, "owl_asleep", "owl");
        bird(WildlifeEntities.RAVEN, RAVEN, BirdKind.RAVEN, RAVEN_SCALE, null, "raven");
        EntityModelLayerRegistry.registerModelLayer(DEER, DeerModel::createLayer);
        EntityModelLayerRegistry.registerModelLayer(DEER_FAWN, DeerModel::createFawnLayer);
        EntityRendererRegistry.register(WildlifeEntities.DEER, DeerRenderer::new);
    }

    private static void bird(EntityType<BirdEntity> type, ModelLayerLocation layer, BirdKind kind, float scale,
                             String asleep, String... textures) {
        EntityModelLayerRegistry.registerModelLayer(layer, () -> BirdModel.createLayer(BirdModel.shape(kind)));
        EntityRendererRegistry.register(type, context -> new BirdRenderer(context, layer, kind, scale, asleep, textures));
    }

    private static ModelLayerLocation layer(String name) {
        return new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(JonaCraftWildlife.MOD_ID, name), "main");
    }
}
