package io.github.codingjona.jonacraft.building.mixin;

import io.github.codingjona.jonacraft.building.LowSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Flame and smoke of seated standing torches. {@code TorchBlock.animateTick} and {@code RedstoneTorchBlock.animateTick}
 * compute {@code pos.getY() + 0.7} and pass it as argument 2 of {@code Level.addParticle(ParticleOptions, DDDDDD)}.
 * The seat offset is computed once at the head (0 for every block the rule does not seat) and added to that argument.
 * Wall torches override {@code animateTick} in their own classes and are not in the object tag: unchanged.
 */
@Mixin({TorchBlock.class, RedstoneTorchBlock.class})
abstract class TorchFlameMixin {
    @Inject(
            method = "animateTick(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V",
            at = @At("HEAD"))
    private void jonacraftBuilding$beginFlames(BlockState state, Level level, BlockPos pos, RandomSource random,
            CallbackInfo callback) {
        LowSupport.beginFlames(state, level, pos);
    }

    @ModifyArg(
            method = "animateTick(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"),
            index = 2)
    private double jonacraftBuilding$seatFlame(double y) {
        return y + LowSupport.flameDy;
    }
}
