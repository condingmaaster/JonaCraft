package io.github.codingjona.jonacraft.survival.client.mixin;

import io.github.codingjona.jonacraft.survival.client.ClientSurvivalState;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Thirst at or below 2 stops sprinting exactly where vanilla stops it for food at or below 6. */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Inject(method = "hasEnoughFoodToStartSprinting", at = @At("RETURN"), cancellable = true, require = 0)
    private void jonacraftSurvival$thirstSprint(CallbackInfoReturnable<Boolean> cir) {
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (cir.getReturnValueZ() && ClientSurvivalState.noSprint() && !self.isPassenger()
                && !self.getAbilities().mayfly) {
            cir.setReturnValue(false);
        }
    }
}
