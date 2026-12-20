package io.github.codingjona.jonacraft.building.mixin;

import io.github.codingjona.jonacraft.building.LowSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Candle flames. {@code AbstractCandleBlock.animateTick} iterates {@code getParticleOffsets(state)} with a lambda that
 * synchronously calls the private static {@code addParticlesAndSound(Level, Vec3, RandomSource)}; that Vec3 is the
 * flame position. The offset is set at the head of {@code animateTick} (0 for candle cakes, which are not seated) and
 * added to the Vec3 argument.
 */
@Mixin(AbstractCandleBlock.class)
abstract class CandleFlameMixin {
    @Inject(
            method = "animateTick(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V",
            at = @At("HEAD"))
    private void jonacraftBuilding$beginFlames(BlockState state, Level level, BlockPos pos, RandomSource random,
            CallbackInfo callback) {
        LowSupport.beginFlames(state, level, pos);
    }

    @ModifyVariable(
            method = "addParticlesAndSound(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/util/RandomSource;)V",
            at = @At("HEAD"),
            argsOnly = true)
    private static Vec3 jonacraftBuilding$seatFlame(Vec3 position) {
        double dy = LowSupport.flameDy;
        return dy == 0 ? position : position.add(0, dy, 0);
    }
}
