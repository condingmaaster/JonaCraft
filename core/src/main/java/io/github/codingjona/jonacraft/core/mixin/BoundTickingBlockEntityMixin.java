package io.github.codingjona.jonacraft.core.mixin;

import io.github.codingjona.jonacraft.core.PerfLedger;
import io.github.codingjona.jonacraft.core.PerfProbe;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Times ticking JonaCraft block entities and counts all ticking block entities while perf is on (server only). */
@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
abstract class BoundTickingBlockEntityMixin {
    @Shadow @Final private BlockEntity blockEntity;
    @Unique private long jonacraft$start;
    @Unique private int jonacraft$module = -1;

    @Inject(method = "tick", at = @At("HEAD"))
    private void jonacraft$begin(CallbackInfo info) {
        if (!PerfProbe.enabled) return;
        // Client levels tick block entities too (integrated server); only the server side is measured.
        if (blockEntity.getLevel() == null || blockEntity.getLevel().isClientSide()) return;
        PerfProbe.ledger().countBlockEntity();
        if (jonacraft$module < 0) jonacraft$module = PerfProbe.moduleOf(blockEntity.getClass());
        if (PerfProbe.isMod(jonacraft$module)) jonacraft$start = PerfProbe.enter(jonacraft$module);
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void jonacraft$end(CallbackInfo info) {
        long start = jonacraft$start;
        if (start == 0L) return;
        jonacraft$start = 0L;
        PerfProbe.exit(jonacraft$module, PerfLedger.Section.BLOCK_ENTITY, start);
    }
}
