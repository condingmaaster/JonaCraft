package io.github.codingjona.jonacraft.combat.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.codingjona.jonacraft.combat.client.ClientAnim;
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
 * First person: right after the method's own first {@code pushPose()} (bytecode offset 46 in 1.21.1), so the
 * move transform applies to both the bare arm ({@code renderPlayerArm}) and held items, and is discarded by the
 * matching {@code popPose()} at the end of the method.
 */
@Mixin(ItemInHandRenderer.class)
abstract class ItemInHandRendererMixin {
    @Inject(
            method = "renderArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", ordinal = 0,
                    shift = At.Shift.AFTER))
    private void jonacraftCombat$moveTransform(AbstractClientPlayer player, float partialTick, float pitch,
            InteractionHand hand, float swingProgress, ItemStack stack, float equippedProgress, PoseStack poseStack,
            MultiBufferSource buffers, int light, CallbackInfo ci) {
        ClientAnim.applyFirstPerson(player, hand == InteractionHand.MAIN_HAND, partialTick, poseStack);
    }
}
