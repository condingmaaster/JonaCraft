package io.github.codingjona.jonacraft.core.mixin;

import io.github.codingjona.jonacraft.core.PerfLedger;
import io.github.codingjona.jonacraft.core.PerfProbe;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Times every server path search while perf is on and charges it to the module whose section asked for it (a
 * JonaCraft goal or entity), or to vanilla.
 */
@Mixin(PathNavigation.class)
abstract class PathNavigationMixin {
    @Shadow @Final protected Mob mob;
    @Unique private long jonacraft$start;
    @Unique private int jonacraft$module;

    @Inject(method = "createPath(Ljava/util/Set;IZIF)Lnet/minecraft/world/level/pathfinder/Path;", at = @At("HEAD"))
    private void jonacraft$begin(Set<BlockPos> targets, int regionOffset, boolean offsetUpward, int accuracy,
                                 float followRange, CallbackInfoReturnable<Path> info) {
        if (!PerfProbe.enabled || mob.level().isClientSide()) return;
        int module = PerfProbe.currentModule();
        jonacraft$module = module;
        jonacraft$start = PerfProbe.enter(module);
    }

    @Inject(method = "createPath(Ljava/util/Set;IZIF)Lnet/minecraft/world/level/pathfinder/Path;", at = @At("RETURN"))
    private void jonacraft$end(Set<BlockPos> targets, int regionOffset, boolean offsetUpward, int accuracy,
                               float followRange, CallbackInfoReturnable<Path> info) {
        long start = jonacraft$start;
        if (start == 0L) return;
        jonacraft$start = 0L;
        PerfProbe.exit(jonacraft$module, PerfLedger.Section.PATH, start);
    }
}
