package io.github.codingjona.jonacraft.terra.fabric.worldgen;

import io.github.codingjona.jonacraft.terra.CrystalGrotto;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/**
 * The generation region of one chunk at its carver step, cut to that chunk. Reads outside the chunk see
 * {@link #OUTSIDE} (not air, not solid, no sturdy face, so no feature attaches to it or grows into it) and writes
 * outside it are dropped. Biomes come from the chunk itself or, outside it, from the biome source, never from a
 * neighbour chunk. So a feature placed through it depends only on the chunk's own terrain (see
 * {@link CrystalGrotto}); its neighbours may be at any earlier status or already decorated.
 *
 * <p>Limit for any future feature in the {@code after_carvers} tag: not overridden, so still reaching outside the
 * chunk or the generation step, are {@code getChunk} (neighbour chunks), {@code scheduleTick} (block and fluid
 * ticks), {@code addFreshEntity} (entities) and {@code getLightEngine}. Such a feature must not use them.
 */
final class ChunkLocalRegion extends WorldGenRegion {
    /** What a read outside the chunk returns. */
    static final BlockState OUTSIDE = Blocks.STRUCTURE_VOID.defaultBlockState();

    private final ChunkAccess chunk;
    private final ChunkPos pos;

    ChunkLocalRegion(ServerLevel level, StaticCache2D<GenerationChunkHolder> cache, ChunkStep step, ChunkAccess chunk) {
        super(level, cache, step, chunk);
        this.chunk = chunk;
        this.pos = chunk.getPos();
    }

    private boolean inside(BlockPos at) {
        return (at.getX() >> 4) == pos.x && (at.getZ() >> 4) == pos.z;
    }

    @Override public BlockState getBlockState(BlockPos at) {
        return inside(at) ? chunk.getBlockState(at) : OUTSIDE;
    }

    @Override public FluidState getFluidState(BlockPos at) {
        return inside(at) ? chunk.getFluidState(at) : Fluids.EMPTY.defaultFluidState();
    }

    @Override public boolean isStateAtPosition(BlockPos at, Predicate<BlockState> predicate) {
        return predicate.test(getBlockState(at));
    }

    @Override public boolean isFluidAtPosition(BlockPos at, Predicate<FluidState> predicate) {
        return predicate.test(getFluidState(at));
    }

    @Override public BlockEntity getBlockEntity(BlockPos at) {
        return inside(at) ? chunk.getBlockEntity(at) : null;
    }

    @Override public boolean ensureCanWrite(BlockPos at) {
        return inside(at) && super.ensureCanWrite(at);
    }

    @Override public boolean setBlock(BlockPos at, BlockState state, int flags, int recursion) {
        return inside(at) && super.setBlock(at, state, flags, recursion);
    }

    @Override public boolean removeBlock(BlockPos at, boolean moving) {
        return inside(at) && super.removeBlock(at, moving);
    }

    @Override public boolean destroyBlock(BlockPos at, boolean drop, Entity breaker, int recursion) {
        return inside(at) && super.destroyBlock(at, drop, breaker, recursion);
    }

    @Override public int getHeight(Heightmap.Types type, int x, int z) {
        return (x >> 4) == pos.x && (z >> 4) == pos.z ? super.getHeight(type, x, z) : getMinBuildHeight();
    }

    @Override public Holder<Biome> getNoiseBiome(int x, int y, int z) {
        if (QuartPos.toSection(x) == pos.x && QuartPos.toSection(z) == pos.z) return chunk.getNoiseBiome(x, y, z);
        return getUncachedNoiseBiome(x, y, z);
    }
}
