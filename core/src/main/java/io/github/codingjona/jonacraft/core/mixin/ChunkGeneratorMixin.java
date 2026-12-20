package io.github.codingjona.jonacraft.core.mixin;

import io.github.codingjona.jonacraft.core.PerfLedger;
import io.github.codingjona.jonacraft.core.PerfProbe;
import io.github.codingjona.jonacraft.core.PerfWorldgen;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Times the feature decoration stage per chunk while perf is on (worker threads, hence a thread-local). */
@Mixin(ChunkGenerator.class)
abstract class ChunkGeneratorMixin {
    @Inject(method = "applyBiomeDecoration", at = @At("HEAD"))
    private void jonacraft$begin(WorldGenLevel level, ChunkAccess chunk, StructureManager structures,
                                 CallbackInfo info) {
        PerfWorldgen.begin(PerfWorldgen.DECORATE);
    }

    @Inject(method = "applyBiomeDecoration", at = @At("RETURN"))
    private void jonacraft$end(WorldGenLevel level, ChunkAccess chunk, StructureManager structures,
                               CallbackInfo info) {
        long nanos = PerfWorldgen.end(PerfWorldgen.DECORATE);
        if (nanos >= 0L) PerfProbe.ledger().recordStage(PerfLedger.Stage.DECORATE, nanos);
    }
}
