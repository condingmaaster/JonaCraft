package io.github.codingjona.jonacraft.core.mixin;

import io.github.codingjona.jonacraft.core.PerfLedger;
import io.github.codingjona.jonacraft.core.PerfProbe;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Times the noise fill and surface stage per chunk while perf is on (worker threads, hence thread-locals). */
@Mixin(NoiseBasedChunkGenerator.class)
abstract class NoiseBasedChunkGeneratorMixin {
    @Unique private static final ThreadLocal<long[]> JONACRAFT$START = ThreadLocal.withInitial(() -> new long[2]);

    @Inject(method = "doFill", at = @At("HEAD"))
    private void jonacraft$beginFill(Blender blender, StructureManager structures, RandomState random,
                                     ChunkAccess chunk, int minCell, int cellCount,
                                     CallbackInfoReturnable<ChunkAccess> info) {
        if (PerfProbe.enabled) JONACRAFT$START.get()[0] = System.nanoTime();
    }

    @Inject(method = "doFill", at = @At("RETURN"))
    private void jonacraft$endFill(Blender blender, StructureManager structures, RandomState random,
                                   ChunkAccess chunk, int minCell, int cellCount,
                                   CallbackInfoReturnable<ChunkAccess> info) {
        // Off: return before touching the thread-local; a stamp left by a stage that threw is overwritten by the
        // next begin while on, so it is never recorded.
        if (!PerfProbe.enabled) return;
        long[] start = JONACRAFT$START.get();
        if (start[0] == 0L) return;
        PerfProbe.ledger().recordStage(PerfLedger.Stage.NOISE, System.nanoTime() - start[0]);
        start[0] = 0L;
    }

    @Inject(method = "buildSurface(Lnet/minecraft/server/level/WorldGenRegion;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/chunk/ChunkAccess;)V",
            at = @At("HEAD"))
    private void jonacraft$beginSurface(WorldGenRegion region, StructureManager structures, RandomState random,
                                        ChunkAccess chunk, CallbackInfo info) {
        if (PerfProbe.enabled) JONACRAFT$START.get()[1] = System.nanoTime();
    }

    @Inject(method = "buildSurface(Lnet/minecraft/server/level/WorldGenRegion;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/chunk/ChunkAccess;)V",
            at = @At("RETURN"))
    private void jonacraft$endSurface(WorldGenRegion region, StructureManager structures, RandomState random,
                                      ChunkAccess chunk, CallbackInfo info) {
        // Off: return before touching the thread-local; a stamp left by a stage that threw is overwritten by the
        // next begin while on, so it is never recorded.
        if (!PerfProbe.enabled) return;
        long[] start = JONACRAFT$START.get();
        if (start[1] == 0L) return;
        PerfLedger ledger = PerfProbe.ledger();
        ledger.recordStage(PerfLedger.Stage.SURFACE, System.nanoTime() - start[1]);
        start[1] = 0L;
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
