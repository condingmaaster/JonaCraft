package io.github.codingjona.jonacraft.wildlife.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.codingjona.jonacraft.wildlife.DeerLogic;
import io.github.codingjona.jonacraft.wildlife.entity.DeerEntity;
import io.github.codingjona.jonacraft.wildlife.entity.JonaCraftWildlife;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

/** Adult model and texture for grown deer, the separate fawn build (scaled with its growth) for calves. */
public final class DeerRenderer extends MobRenderer<DeerEntity, DeerModel> {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(JonaCraftWildlife.MOD_ID, "textures/entity/deer.png");
    private static final ResourceLocation FAWN_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(JonaCraftWildlife.MOD_ID, "textures/entity/deer_fawn.png");
    private static final float ADULT_SHADOW = 0.5f;

    private final DeerModel adult;
    private final DeerModel fawn;

    public DeerRenderer(EntityRendererProvider.Context context) {
        super(context, new DeerModel(context.bakeLayer(WildlifeClient.DEER), DeerModel.ADULT), ADULT_SHADOW);
        this.adult = model;
        this.fawn = new DeerModel(context.bakeLayer(WildlifeClient.DEER_FAWN), DeerModel.FAWN);
    }

    @Override
    public void render(DeerEntity entity, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int light) {
        model = entity.isBaby() ? fawn : adult;
        super.render(entity, yaw, partialTick, poseStack, buffers, light);
    }

    /**
     * The shadow follows the drawn fawn size. Replaces (not multiplies) vanilla's {@code MobRenderer} rule, which
     * would scale {@code shadowRadius} by the hitbox age scale on top of our own growth scale.
     */
    @Override
    protected float getShadowRadius(DeerEntity entity) {
        return entity.isBaby() ? ADULT_SHADOW * DeerLogic.fawnScale(entity.growth()) : ADULT_SHADOW;
    }

    @Override
    protected void scale(DeerEntity entity, PoseStack poseStack, float partialTick) {
        if (entity.isBaby()) {
            float s = DeerLogic.fawnScale(entity.growth());
            poseStack.scale(s, s, s);
        }
    }

    @Override
    public ResourceLocation getTextureLocation(DeerEntity entity) {
        return entity.isBaby() ? FAWN_TEXTURE : TEXTURE;
    }
}
