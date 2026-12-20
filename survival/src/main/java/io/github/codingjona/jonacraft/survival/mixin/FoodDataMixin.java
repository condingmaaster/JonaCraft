package io.github.codingjona.jonacraft.survival.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.codingjona.jonacraft.survival.rules.SurvivalHooks;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Adds one condition to vanilla natural regeneration: {@code player.isHurt()} is read only by the two regeneration
 * branches of {@code FoodData.tick} (checked against the 1.21.1 bytecode), so treating the player as "not hurt"
 * there skips healing and the healing exhaustion together. Starvation and hunger numbers are untouched.
 */
@Mixin(FoodData.class)
public abstract class FoodDataMixin {
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;isHurt()Z"), require = 0)
    private boolean jonacraftSurvival$regen(boolean hurt, @Local(argsOnly = true) Player player) {
        return hurt && SurvivalHooks.allowNaturalRegen(player);
    }
}
