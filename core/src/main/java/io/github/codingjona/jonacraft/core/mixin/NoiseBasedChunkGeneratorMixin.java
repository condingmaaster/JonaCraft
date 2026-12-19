package io.github.codingjona.jonacraft.core.mixin;

import io.github.codingjona.jonacraft.core.PerfLedger;
import io.github.codingjona.jonacraft.core.PerfProbe;
import io.github.codingjona.jonacraft.core.PerfWorldgen;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Times the noise fill and surface stage per chunk while perf is on (worker threads, hence thread-locals). */
@Mixin(NoiseBasedChunkGenerator.class)
abstract class NoiseBasedChunkGeneratorMixin {
    @Inject(method = "doFill", at = @At("HEAD"))
    private void jonacraft$beginFill(Blender blender, StructureManager structures, RandomState random,
                                     ChunkAccess chunk, int minCell, int cellCount,
                                     CallbackInfoReturnable<ChunkAccess> info) {
        PerfWorldgen.begin(PerfWorldgen.NOISE);
    }

    @Inject(method = "doFill", at = @At("RETURN"))
    private void jonacraft$endFill(Blender blender, StructureManager structures, RandomState random,
                                   ChunkAccess chunk, int minCell, int cellCount,
                                   CallbackInfoReturnable<ChunkAccess> info) {
        long nanos = PerfWorldgen.end(PerfWorldgen.NOISE);
        if (nanos >= 0L) PerfProbe.ledger().recordStage(PerfLedger.Stage.NOISE, nanos);
    }

    @Inject(method = "buildSurface(Lnet/minecraft/server/level/WorldGenRegion;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/chunk/ChunkAccess;)V",
            at = @At("HEAD"))
    private void jonacraft$beginSurface(WorldGenRegion region, StructureManager structures, RandomState random,
                                        ChunkAccess chunk, CallbackInfo info) {
        PerfWorldgen.begin(PerfWorldgen.SURFACE);
    }

    @Inject(method = "buildSurface(Lnet/minecraft/server/level/WorldGenRegion;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/chunk/ChunkAccess;)V",
            at = @At("RETURN"))
    private void jonacraft$endSurface(WorldGenRegion region, StructureManager structures, RandomState random,
                                      ChunkAccess chunk, CallbackInfo info) {
        long nanos = PerfWorldgen.end(PerfWorldgen.SURFACE);
        if (nanos < 0L) return;
        PerfLedger ledger = PerfProbe.ledger();
        ledger.recordStage(PerfLedger.Stage.SURFACE, nanos);
        // Terrain digest (after the timing, so it is not counted as surface cost): profile independence check.
        long hash = 0xcbf29ce484222325L;
        for (LevelChunkSection section : chunk.getSections()) {
            if (section.hasOnlyAir()) {
                hash = (hash ^ 0x5bd1e995L) * 0x100000001b3L;
                continue;
            }
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        hash = (hash ^ Block.getId(section.getBlockState(x, y, z))) * 0x100000001b3L;
                    }
                }
            }
        }
        ledger.recordTerrain(chunk.getPos().x, chunk.getPos().z, hash);
    }
}
