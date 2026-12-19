package io.github.codingjona.jonacraft.core.mixin;

import io.github.codingjona.jonacraft.core.PerfLedger;
import io.github.codingjona.jonacraft.core.PerfProbe;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Times the feature decoration stage per chunk while perf is on (worker threads, hence a thread-local). */
@Mixin(ChunkGenerator.class)
abstract class ChunkGeneratorMixin {
    @Unique private static final ThreadLocal<long[]> JONACRAFT$START = ThreadLocal.withInitial(() -> new long[1]);

    @Inject(method = "applyBiomeDecoration", at = @At("HEAD"))
    private void jonacraft$begin(WorldGenLevel level, ChunkAccess chunk, StructureManager structures,
                                 CallbackInfo info) {
        if (PerfProbe.enabled) JONACRAFT$START.get()[0] = System.nanoTime();
    }

    @Inject(method = "applyBiomeDecoration", at = @At("RETURN"))
    private void jonacraft$end(WorldGenLevel level, ChunkAccess chunk, StructureManager structures,
                               CallbackInfo info) {
        // Off: return before touching the thread-local; a stamp left by a stage that threw is overwritten by the
        // next begin while on, so it is never recorded.
        if (!PerfProbe.enabled) return;
        long[] start = JONACRAFT$START.get();
        if (start[0] == 0L) return;
        PerfProbe.ledger().recordStage(PerfLedger.Stage.DECORATE, System.nanoTime() - start[0]);
        start[0] = 0L;
    }
}
