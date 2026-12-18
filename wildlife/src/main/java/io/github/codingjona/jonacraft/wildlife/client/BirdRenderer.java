package io.github.codingjona.jonacraft.wildlife.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.codingjona.jonacraft.wildlife.entity.BirdEntity;
import io.github.codingjona.jonacraft.wildlife.entity.JonaCraftWildlife;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

/** Renders one bird species; the texture variant comes from the individual's UUID. */
public final class BirdRenderer extends MobRenderer<BirdEntity, BirdModel> {
    private final ResourceLocation[] textures;
    private final float scale;

    public BirdRenderer(EntityRendererProvider.Context context, ModelLayerLocation layer, float scale,
                        String... textureNames) {
        super(context, new BirdModel(context.bakeLayer(layer)), 0.2f * scale);
        this.scale = scale;
        this.textures = new ResourceLocation[textureNames.length];
        for (int i = 0; i < textureNames.length; i++) {
            textures[i] = ResourceLocation.fromNamespaceAndPath(JonaCraftWildlife.MOD_ID,
                    "textures/entity/" + textureNames[i] + ".png");
        }
    }

    @Override
    public ResourceLocation getTextureLocation(BirdEntity entity) {
        return textures[Math.floorMod(entity.variant(), textures.length)];
    }

    @Override
    protected void scale(BirdEntity entity, PoseStack poseStack, float partialTick) {
        poseStack.scale(scale, scale, scale);
    }
}
