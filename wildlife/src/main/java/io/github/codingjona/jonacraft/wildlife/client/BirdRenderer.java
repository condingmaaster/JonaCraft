package io.github.codingjona.jonacraft.wildlife.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.codingjona.jonacraft.wildlife.BirdLogic.State;
import io.github.codingjona.jonacraft.wildlife.entity.BirdEntity;
import io.github.codingjona.jonacraft.wildlife.entity.BirdKind;
import io.github.codingjona.jonacraft.wildlife.entity.JonaCraftWildlife;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

/**
 * Renders one bird species; the texture variant comes from the individual's UUID. A species may have a second
 * "asleep" texture (closed eyes) that is shown while the bird roosts.
 */
public final class BirdRenderer extends MobRenderer<BirdEntity, BirdModel> {
    private final ResourceLocation[] textures;
    private final ResourceLocation asleep;
    private final float scale;

    public BirdRenderer(EntityRendererProvider.Context context, ModelLayerLocation layer, BirdKind kind, float scale,
                        String asleepTexture, String... textureNames) {
        super(context, new BirdModel(context.bakeLayer(layer), kind), 0.2f * scale);
        this.scale = scale;
        this.asleep = asleepTexture == null ? null : texture(asleepTexture);
        this.textures = new ResourceLocation[textureNames.length];
        for (int i = 0; i < textureNames.length; i++) textures[i] = texture(textureNames[i]);
    }

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(JonaCraftWildlife.MOD_ID, "textures/entity/" + name + ".png");
    }

    @Override
    public ResourceLocation getTextureLocation(BirdEntity entity) {
        if (asleep != null && entity.birdState() == State.ROOSTING) return asleep;
        return textures[Math.floorMod(entity.variant(), textures.length)];
    }

    @Override
    protected void scale(BirdEntity entity, PoseStack poseStack, float partialTick) {
        poseStack.scale(scale, scale, scale);
    }
}
