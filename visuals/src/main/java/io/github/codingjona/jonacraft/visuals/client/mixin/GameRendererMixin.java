package io.github.codingjona.jonacraft.visuals.client.mixin;

import io.github.codingjona.jonacraft.visuals.client.PassThroughPlants;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Crosshair pick through plants. {@code pick(Entity, double, double, float)} is the private helper
 * of {@code GameRenderer.pick(float)}, whose result becomes {@code Minecraft.hitResult} and
 * {@code crosshairPickEntity}. Vanilla limits its entity search to the distance of the block hit,
 * which is what makes a plant shield a mob; at both RETURNs the result is handed to
 * {@link PassThroughPlants}, which only ever replaces a block hit on a pass-through plant.
 */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Inject(
            method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;",
            at = @At("RETURN"),
            cancellable = true)
    private void jonacraftVisuals$pickThroughPlants(
            Entity camera, double blockRange, double entityRange, float partialTick, CallbackInfoReturnable<HitResult> cir) {
        HitResult vanilla = cir.getReturnValue();
        HitResult result = PassThroughPlants.afterPick(camera, entityRange, partialTick, vanilla);
        if (result != vanilla) cir.setReturnValue(result);
    }
}
