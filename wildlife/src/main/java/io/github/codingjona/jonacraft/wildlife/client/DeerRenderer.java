package io.github.codingjona.jonacraft.wildlife.client;

import io.github.codingjona.jonacraft.wildlife.entity.DeerEntity;
import io.github.codingjona.jonacraft.wildlife.entity.JonaCraftWildlife;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

public final class DeerRenderer extends MobRenderer<DeerEntity, DeerModel> {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(JonaCraftWildlife.MOD_ID, "textures/entity/deer.png");

    public DeerRenderer(EntityRendererProvider.Context context) {
        super(context, new DeerModel(context.bakeLayer(WildlifeClient.DEER)), 0.5f);
    }

    @Override
    public ResourceLocation getTextureLocation(DeerEntity entity) {
        return TEXTURE;
    }
}
