package io.github.codingjona.jonacraft.survival.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.codingjona.jonacraft.survival.rules.Drinking;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BottleItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Marks a bottle filled from murky or salt water (vanilla custom_data). Dragon's breath passes through unchanged. */
@Mixin(BottleItem.class)
public abstract class BottleItemMixin {
    @WrapOperation(method = "use", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/BottleItem;"
            + "turnBottleIntoItem(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/player/Player;"
            + "Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemStack;"), require = 0)
    private ItemStack jonacraftSurvival$mark(BottleItem self, ItemStack bottles, Player player, ItemStack filled,
                                            Operation<ItemStack> original) {
        return original.call(self, bottles, player, Drinking.markFilledBottle(player, filled));
    }
}
