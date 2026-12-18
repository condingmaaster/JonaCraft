package io.github.codingjona.jonacraft.building.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.codingjona.jonacraft.building.LowSupport;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.SkullBlockRenderer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Floor heads are drawn by {@code SkullBlockRenderer.render(SkullBlockEntity, float, PoseStack, MultiBufferSource,
 * int, int)}, which never asks {@code getOffset}. Around its single {@code renderSkull(...)} call the pose is
 * translated by the seat offset (push before, pop after, only when the offset is not 0). Wall skulls are
 * {@code WallSkullBlock}, not {@code SkullBlock}, and are never touched; items and mobs wearing heads call the static
 * {@code renderSkull} directly and are unaffected.
 */
@Mixin(SkullBlockRenderer.class)
abstract class SkullBlockRendererMixin {
    private static final String RENDER =
            "render(Lnet/minecraft/world/level/block/entity/SkullBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V";
    private static final String RENDER_SKULL =
            "Lnet/minecraft/client/renderer/blockentity/SkullBlockRenderer;renderSkull(Lnet/minecraft/core/Direction;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/model/SkullModelBase;Lnet/minecraft/client/renderer/RenderType;)V";

    @Unique
    private boolean jonacraftBuilding$pushed;

    @Inject(method = RENDER, at = @At(value = "INVOKE", target = RENDER_SKULL))
    private void jonacraftBuilding$seatHead(SkullBlockEntity skull, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay, CallbackInfo callback) {
        jonacraftBuilding$pushed = false;
        BlockState state = skull.getBlockState();
        Level level = skull.getLevel();
        if (level == null || !(state.getBlock() instanceof SkullBlock)) {
            return;
        }
        double dy = LowSupport.seatOffset(state, level, skull.getBlockPos());
        if (dy != 0) {
            pose.pushPose();
            pose.translate(0, dy, 0);
            jonacraftBuilding$pushed = true;
        }
    }

    @Inject(method = RENDER, at = @At(value = "INVOKE", target = RENDER_SKULL, shift = At.Shift.AFTER))
    private void jonacraftBuilding$unseatHead(SkullBlockEntity skull, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay, CallbackInfo callback) {
        if (jonacraftBuilding$pushed) {
            pose.popPose();
            jonacraftBuilding$pushed = false;
        }
    }
}
