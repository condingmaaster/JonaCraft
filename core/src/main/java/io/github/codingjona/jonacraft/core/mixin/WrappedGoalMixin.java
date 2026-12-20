package io.github.codingjona.jonacraft.core.mixin;

import io.github.codingjona.jonacraft.core.PerfLedger;
import io.github.codingjona.jonacraft.core.PerfProbe;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Times JonaCraft goals (any module) when {@code /jonacraft perf} is on; vanilla goals are never timed. */
@Mixin(WrappedGoal.class)
abstract class WrappedGoalMixin {
    @Shadow @Final private Goal goal;
    @Unique private long jonacraft$start;
    @Unique private int jonacraft$module = -1;

    @Unique
    private void jonacraft$begin() {
        if (!PerfProbe.enabled) return;
        if (jonacraft$module < 0) jonacraft$module = PerfProbe.moduleOf(goal.getClass());
        if (PerfProbe.isMod(jonacraft$module)) jonacraft$start = PerfProbe.enter(jonacraft$module);
    }

    @Unique
    private void jonacraft$end() {
        long start = jonacraft$start;
        if (start == 0L) return;
        jonacraft$start = 0L;
        PerfProbe.exit(jonacraft$module, PerfLedger.Section.GOAL, start);
    }

    @Inject(method = {"canUse", "canContinueToUse"}, at = @At("HEAD"))
    private void jonacraft$beginTest(CallbackInfoReturnable<Boolean> info) { jonacraft$begin(); }

    @Inject(method = {"canUse", "canContinueToUse"}, at = @At("RETURN"))
    private void jonacraft$endTest(CallbackInfoReturnable<Boolean> info) { jonacraft$end(); }

    @Inject(method = {"start", "stop", "tick"}, at = @At("HEAD"))
    private void jonacraft$beginRun(CallbackInfo info) { jonacraft$begin(); }

    @Inject(method = {"start", "stop", "tick"}, at = @At("RETURN"))
    private void jonacraft$endRun(CallbackInfo info) { jonacraft$end(); }
}
