package io.github.codingjona.jonacraft.core.mixin;

import io.github.codingjona.jonacraft.core.SeasonClock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Crops (and stems, which call the same method) grow faster in summer and slower in winter: the vanilla growth
 * speed is multiplied by the season factor. One multiplication per random tick of a crop; nothing else changes.
 */
@Mixin(CropBlock.class)
abstract class CropBlockMixin {
    @Inject(method = "getGrowthSpeed", at = @At("RETURN"), cancellable = true, require = 0)
    private static void jonacraft$season(Block block, BlockGetter getter, BlockPos pos, CallbackInfoReturnable<Float> cir) {
        if (getter instanceof Level level) cir.setReturnValue(cir.getReturnValueF() * SeasonClock.growthFactor(level));
    }
}
