package io.github.codingjona.jonacraft.visuals.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.codingjona.jonacraft.visuals.client.VisualsHooks;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * First-person only: {@code renderArmWithItem} is reached solely from
 * {@code ItemInHandRenderer.renderHandsWithItems}. The hook runs directly before each of the two
 * {@code renderItem} calls in that method (crossbow branch and generic branch), i.e. after vanilla
 * has positioned the hand, so scaling shrinks the item around its own anchor. The method's own
 * pushPose/popPose pair discards the change afterwards.
 */
@Mixin(ItemInHandRenderer.class)
abstract class ItemInHandRendererMixin {
    @Inject(
            method = "renderArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void jonacraftVisuals$beforeFirstPersonItem(
            AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand, float swingProgress,
            ItemStack stack, float equippedProgress, PoseStack poseStack, MultiBufferSource buffers, int light,
            CallbackInfo callback) {
        VisualsHooks.beforeFirstPersonItem(player, hand, stack, poseStack);
    }
}
