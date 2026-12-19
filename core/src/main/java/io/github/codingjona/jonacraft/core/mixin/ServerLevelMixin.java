package io.github.codingjona.jonacraft.core.mixin;

import io.github.codingjona.jonacraft.core.PerfLedger;
import io.github.codingjona.jonacraft.core.PerfProbe;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Times the whole tick of JonaCraft-owned entity types and counts all ticked entities while perf is on. */
@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
    // tickNonPassenger never nests within one level (passengers go through tickPassenger).
    @Unique private long jonacraft$start;
    @Unique private int jonacraft$module;

    @Inject(method = "tickNonPassenger", at = @At("HEAD"))
    private void jonacraft$begin(Entity entity, CallbackInfo info) {
        if (!PerfProbe.enabled) return;
        PerfProbe.ledger().countEntity();
        int module = PerfProbe.moduleOf(entity.getClass());
        if (!PerfProbe.isMod(module)) return;
        jonacraft$module = module;
        jonacraft$start = PerfProbe.enter(module);
    }

    @Inject(method = "tickNonPassenger", at = @At("RETURN"))
    private void jonacraft$end(Entity entity, CallbackInfo info) {
        long start = jonacraft$start;
        if (start == 0L) return;
        jonacraft$start = 0L;
        PerfProbe.exit(jonacraft$module, PerfLedger.Section.ENTITY, start);
    }
}
