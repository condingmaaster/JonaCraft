package io.github.codingjona.jonacraft.building.mixin;

import io.github.codingjona.jonacraft.building.LowSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Standing torches (torch, soul torch, redstone torch): {@code BaseTorchBlock.canSurvive} returns
 * {@code canSupportCenter(level, pos.below(), UP)}. Wall torches override it in their own classes and stay vanilla.
 */
@Mixin(BaseTorchBlock.class)
abstract class BaseTorchBlockMixin {
    @Inject(
            method = "canSurvive(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z",
            at = @At("RETURN"),
            cancellable = true)
    private void jonacraftBuilding$lowSupport(BlockState state, LevelReader level, BlockPos pos,
            CallbackInfoReturnable<Boolean> callback) {
        if (!callback.getReturnValueZ() && LowSupport.survivesOnLowSupport(state, level, pos)) {
            callback.setReturnValue(true);
        }
    }
}
