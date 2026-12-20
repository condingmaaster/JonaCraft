package io.github.codingjona.jonacraft.industry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Several part renderers drawn for one block entity (gauge needle plus axle, the three gearbox axles). Its view
 * distance is the largest of its parts', so the profile's part distance applies here too; a bare lambda renderer
 * would fall back to Minecraft's fixed 64 blocks.
 */
public final class CompositeRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
    private final List<BlockEntityRenderer<T>> parts;
    private final int viewDistance;

    public CompositeRenderer(List<? extends BlockEntityRenderer<T>> parts) {
        if (parts.isEmpty()) throw new IllegalArgumentException("no parts");
        this.parts = List.copyOf(parts);
        int distance = 0;
        for (BlockEntityRenderer<T> part : this.parts) distance = Math.max(distance, part.getViewDistance());
        this.viewDistance = distance;
    }

    @Override public int getViewDistance() { return viewDistance; }

    @Override public void render(T entity, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                                 int packedLight, int packedOverlay) {
        for (BlockEntityRenderer<T> part : parts) {
            part.render(entity, partialTick, poseStack, buffers, packedLight, packedOverlay);
        }
    }
}
