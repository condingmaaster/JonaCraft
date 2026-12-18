package io.github.codingjona.jonacraft.combat.client.mixin;

import io.github.codingjona.jonacraft.combat.client.ClientAnim;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Third person: adds the synced move pose at the end of {@code HumanoidModel.setupAnim}. {@code PlayerModel}
 * calls this method first and then copies sleeves/pants/jacket from the arms/legs/body, so the outer skin layer
 * follows. Only players with an active move are touched.
 */
@Mixin(HumanoidModel.class)
abstract class HumanoidModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void jonacraftCombat$applyMovePose(LivingEntity entity, float limbSwing, float limbSwingAmount,
            float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        ClientAnim.applyThirdPerson((HumanoidModel<?>) (Object) this, entity, ageInTicks);
    }
}
