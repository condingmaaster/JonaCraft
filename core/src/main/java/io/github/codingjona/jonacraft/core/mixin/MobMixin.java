package io.github.codingjona.jonacraft.core.mixin;

import io.github.codingjona.jonacraft.core.PerfLedger;
import io.github.codingjona.jonacraft.core.PerfProbe;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Times JonaCraft move controls (e.g. the smoothed land movement) while perf is on (server only). */
@Mixin(Mob.class)
abstract class MobMixin {
    @Shadow protected MoveControl moveControl;
    @Unique private long jonacraft$moveStart;
    @Unique private int jonacraft$moveModule;

    @Inject(method = "serverAiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/control/MoveControl;tick()V"))
    private void jonacraft$beginMove(CallbackInfo info) {
        if (!PerfProbe.enabled || ((Mob) (Object) this).level().isClientSide()) return;
        int module = PerfProbe.moduleOf(moveControl.getClass());
        if (!PerfProbe.isMod(module)) return;
        jonacraft$moveModule = module;
        jonacraft$moveStart = PerfProbe.enter(module);
    }

    @Inject(method = "serverAiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/control/MoveControl;tick()V", shift = At.Shift.AFTER))
    private void jonacraft$endMove(CallbackInfo info) {
        long start = jonacraft$moveStart;
        if (start == 0L) return;
        jonacraft$moveStart = 0L;
        PerfProbe.exit(jonacraft$moveModule, PerfLedger.Section.MOVE, start);
    }
}
