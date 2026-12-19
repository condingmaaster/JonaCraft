package io.github.codingjona.jonacraft.visuals.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.codingjona.jonacraft.visuals.client.VisualsHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Only {@code renderFire} is touched; {@code renderWater} and {@code renderTex} (block suffocation)
 * stay vanilla. HEAD shifts the pose down and lowers the shader colour alpha (the fire quads are
 * drawn immediately inside the method with the position_tex_color shader, whose ColorModulator is
 * that colour); RETURN restores both.
 */
@Mixin(ScreenEffectRenderer.class)
abstract class ScreenEffectRendererMixin {
    @Inject(
            method = "renderFire(Lnet/minecraft/client/Minecraft;Lcom/mojang/blaze3d/vertex/PoseStack;)V",
            at = @At("HEAD"),
            cancellable = true)
    private static void jonacraftVisuals$beforeFire(Minecraft minecraft, PoseStack poseStack, CallbackInfo callback) {
        if (VisualsHooks.beforeFire(minecraft, poseStack)) callback.cancel();
    }

    @Inject(
            method = "renderFire(Lnet/minecraft/client/Minecraft;Lcom/mojang/blaze3d/vertex/PoseStack;)V",
            at = @At("RETURN"))
    private static void jonacraftVisuals$afterFire(Minecraft minecraft, PoseStack poseStack, CallbackInfo callback) {
        VisualsHooks.afterFire(poseStack);
    }
}
