package io.github.codingjona.jonacraft.survival.client.mixin;

import io.github.codingjona.jonacraft.survival.client.JonaCraftSurvivalClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sneak + empty main hand on water: drink instead of vanilla's use (which does nothing with an empty hand there). */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Shadow
    private int rightClickDelay;

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void jonacraftSurvival$drink(CallbackInfo ci) {
        if (JonaCraftSurvivalClient.tryDrink((Minecraft) (Object) this)) {
            rightClickDelay = 4; // same repeat delay as vanilla use
            ci.cancel();
        }
    }
}
