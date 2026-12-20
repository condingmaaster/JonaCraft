package io.github.codingjona.jonacraft.combat.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.codingjona.jonacraft.combat.client.ClientAnim;
import io.github.codingjona.jonacraft.combat.client.ClientReactions;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Two rotations added at the end of
 * {@code LivingEntityRenderer.setupRotations(T, PoseStack, float, float, float, float)} (verified with javap in the
 * mapped 1.21.1 jar; the erased type of T is {@code LivingEntity}): for a player with an active move pose, the root
 * turn and lean around the hips ({@code ClientAnim.applyRoot}); for a mob with a running reaction, lying down on its
 * back (knockdown) or a sway (stumble, stun) ({@code ClientReactions.applyRotations}). Both return at once when
 * nothing is playing. {@code require = 0}: if another mod makes the injection fail the game still starts, the mob
 * simply does not lie down and the player's body does not turn.
 */
@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererMixin {
    @Inject(method = "setupRotations(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V",
            at = @At("TAIL"), require = 0)
    private void jonacraftCombat$reactionRotation(LivingEntity entity, PoseStack poseStack, float ageInTicks,
            float bodyYaw, float partialTick, float scale, CallbackInfo ci) {
        ClientAnim.applyRoot(entity, poseStack, ageInTicks); // the player's own move pose: turn and lean at the hips
        ClientReactions.applyRotations(entity, poseStack, partialTick); // own clock: getBob is overridden by chicken, wolf, parrot
    }
}
