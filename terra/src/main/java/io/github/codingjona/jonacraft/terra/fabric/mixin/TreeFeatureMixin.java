package io.github.codingjona.jonacraft.terra.fabric.mixin;

import io.github.codingjona.jonacraft.terra.fabric.worldgen.StreamCache;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelSimulatedReader;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps trees out of mountain stream water. {@code TreeFeature.validTreePos} is the one check every trunk,
 * branch and leaf of a tree feature passes before it is placed; vanilla allows water there (water is in
 * {@code #replaceable_by_trees}), so a tree decorating after the streams, also from a neighbouring chunk, turned
 * stream cells into leaves and the stream water around them reacted. Here a water block in a column of a planned
 * stream counts as occupied (see {@link StreamCache#guardsWater}); everything else, every other world type and
 * all other water keep the vanilla answer.
 */
@Mixin(TreeFeature.class)
abstract class TreeFeatureMixin {
    @Inject(method = "validTreePos", at = @At("HEAD"), cancellable = true)
    private static void jonacraftTerra$keepStreamWater(LevelSimulatedReader level, BlockPos pos,
            CallbackInfoReturnable<Boolean> cir) {
        if (StreamCache.guardsWater(level, pos)) cir.setReturnValue(false);
    }
}
