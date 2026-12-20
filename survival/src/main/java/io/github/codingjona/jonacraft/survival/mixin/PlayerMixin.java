package io.github.codingjona.jonacraft.survival.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.codingjona.jonacraft.survival.rules.SurvivalHooks;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Activity measure for thirst/tiredness, and food variety on the vanilla eat path. */
@Mixin(Player.class)
public abstract class PlayerMixin {
    @Inject(method = "causeFoodExhaustion", at = @At("HEAD"), require = 0)
    private void jonacraftSurvival$exhaustion(float amount, CallbackInfo ci) {
        SurvivalHooks.onExhaustion((Player) (Object) this, amount);
    }

    @ModifyVariable(method = "eat(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;"
            + "Lnet/minecraft/world/food/FoodProperties;)Lnet/minecraft/world/item/ItemStack;",
            at = @At("HEAD"), argsOnly = true, require = 0)
    private FoodProperties jonacraftSurvival$variety(FoodProperties props, @Local(argsOnly = true) ItemStack stack) {
        return SurvivalHooks.onEat((Player) (Object) this, stack, props);
    }
}
