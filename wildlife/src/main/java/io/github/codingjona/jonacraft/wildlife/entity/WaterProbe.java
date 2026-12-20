package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.WaterSearch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Level-backed answers for {@link WaterSearch}. Every read is guarded by a loaded-chunk check (never loads a chunk);
 * one mutable position is reused. Server thread only, one probe per goal.
 */
final class WaterProbe implements WaterSearch.Probe {
    private final Level level;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    long reads;

    WaterProbe(Level level) {
        this.level = level;
    }

    @Override
    public boolean loaded(int x, int z) {
        return level.hasChunk(x >> 4, z >> 4);
    }

    @Override
    public int surface(int x, int z) {
        // The Probe contract: nothing outside loaded chunks is read. An unloaded column answers "no ground".
        if (!loaded(x, z)) return level.getMinBuildHeight();
        reads++;
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    @Override
    public boolean water(int x, int y, int z) {
        if (!loaded(x, z)) return false;
        reads++;
        return level.getFluidState(pos.set(x, y, z)).is(FluidTags.WATER);
    }

    @Override
    public boolean standable(int x, int y, int z) {
        if (!loaded(x, z)) return false;
        reads += 3;
        BlockState ground = level.getBlockState(pos.set(x, y - 1, z));
        if (!ground.isFaceSturdy(level, pos, Direction.UP) || !ground.getFluidState().isEmpty()) return false;
        for (int dy = 0; dy <= 1; dy++) {
            BlockState state = level.getBlockState(pos.set(x, y + dy, z));
            if (!state.getFluidState().isEmpty() || !state.getCollisionShape(level, pos).isEmpty()) return false;
        }
        return true;
    }

    /** Sheltered from the sky by leaves (the cheapest roof test: two heightmap reads). */
    boolean sheltered(int x, int z) {
        if (!loaded(x, z)) return false;
        reads += 2;
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z)
                > level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }
}
