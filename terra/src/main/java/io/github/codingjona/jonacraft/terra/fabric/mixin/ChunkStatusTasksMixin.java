package io.github.codingjona.jonacraft.terra.fabric.mixin;

import io.github.codingjona.jonacraft.terra.fabric.worldgen.AfterCarvers;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Runs {@link AfterCarvers} at the end of a chunk's carver step, on the same worker thread, before the chunk can be
 * decorated or written by a neighbour. Inert unless the world uses the Highlands noise settings.
 *
 * <p>Optional ({@code require = 0}): if another mod changes {@code generateCarvers} so this does not match, the
 * game still starts, without citrine grottos; {@code TerraMixinPlugin} logs which case applies.
 */
@Mixin(ChunkStatusTasks.class)
abstract class ChunkStatusTasksMixin {
    @Inject(method = "generateCarvers", at = @At("RETURN"), require = 0)
    private static void jonacraftTerra$afterCarvers(WorldGenContext context, ChunkStep step,
            StaticCache2D<GenerationChunkHolder> cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        AfterCarvers.place(context.level(), context.generator(), cache, step, chunk);
    }
}
