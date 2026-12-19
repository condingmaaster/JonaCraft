package io.github.codingjona.jonacraft.terra.fabric.worldgen;

import io.github.codingjona.jonacraft.terra.GenerationCache;
import io.github.codingjona.jonacraft.terra.StreamPlanner;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

/**
 * Surface water above the ground of a column as the game's aquifer places it, computed from the seed alone (no
 * chunk is read or generated). Above sea level this is the only water a Highlands world has before features run:
 * the lakes and pools of the noise aquifer (rivers above sea level are dry valleys).
 *
 * <p>The vanilla aquifer needs a {@code NoiseChunk} only for its preliminary surface level. This subclass is built
 * once (one noise cell, a negligible cost) and answers that level itself: the same scan of the initial density
 * without jaggedness on quart-aligned columns as vanilla, through a memoised router copy and a bounded cache, so it
 * may be shared by threads. For every query a fresh aquifer is created for the chunk of the column (the aquifer
 * keeps per-instance caches and is not thread-safe), with the generator's fluid picker rebuilt from the settings
 * (lava below y -54, the default fluid up to sea level).
 *
 * <p>Differences from the water in the generated chunk: vanilla passes the interpolated density with structure
 * terrain adaptation, this passes the router's density at the point (the solid/air boundary may move by a block),
 * and the vanilla aquifer reads erosion and depth from per-chunk quart caches, which only decide deep dark regions
 * far below the surface. Carvers and features (which may drain or fill a pool) are not known here.
 */
final class LakeProbe extends NoiseChunk {
    /** Highest water column scanned above the ground; deeper lakes report this height as their surface. */
    static final int MAX_DEPTH = 48;
    private static final int SURFACE_GENERATION = 16_384;
    /** No structure terrain adaptation (the vanilla marker is not accessible; the probe never uses its own router). */
    private static final DensityFunctions.BeardifierOrMarker NO_STRUCTURES = new DensityFunctions.BeardifierOrMarker() {
        @Override public double compute(FunctionContext context) {
            return 0;
        }

        @Override public double minValue() {
            return 0;
        }

        @Override public double maxValue() {
            return 0;
        }
    };

    private final RandomState random;
    private final NoiseSettings noise;
    private final Aquifer.FluidPicker picker;
    private final boolean enabled;
    private final GenerationCache<Long, Integer> surfaces = new GenerationCache<>(SURFACE_GENERATION);
    private final ConcurrentLinkedQueue<StreamDensity> initial = new ConcurrentLinkedQueue<>();

    static LakeProbe create(RandomState random, NoiseGeneratorSettings settings, NoiseSettings noise) {
        return new LakeProbe(random, settings, noise, picker(settings));
    }

    private LakeProbe(RandomState random, NoiseGeneratorSettings settings, NoiseSettings noise, Aquifer.FluidPicker picker) {
        super(1, random, 0, 0, noise, NO_STRUCTURES, settings, picker, Blender.empty());
        this.random = random;
        this.noise = noise;
        this.picker = picker;
        this.enabled = settings.isAquifersEnabled();
    }

    /** NoiseBasedChunkGenerator.createFluidPicker. */
    private static Aquifer.FluidPicker picker(NoiseGeneratorSettings settings) {
        Aquifer.FluidStatus lava = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState());
        int sea = settings.seaLevel();
        Aquifer.FluidStatus water = new Aquifer.FluidStatus(sea, settings.defaultFluid());
        return (x, y, z) -> y < Math.min(-54, sea) ? lava : water;
    }

    /** As NoiseChunk.preliminarySurfaceLevel (same quart column, same scan, same threshold), thread-safe. */
    @Override public int preliminarySurfaceLevel(int x, int z) {
        int qx = QuartPos.toBlock(QuartPos.fromBlock(x)), qz = QuartPos.toBlock(QuartPos.fromBlock(z));
        long key = StreamPlanner.key(qx, qz);
        Integer known = surfaces.get(key);
        if (known != null) return known;
        StreamDensity density = initial.poll();
        if (density == null) density = new StreamDensity(random.router().initialDensityWithoutJaggedness());
        int level = Integer.MAX_VALUE;
        try {
            for (int y = noise.minY() + noise.height(); y >= noise.minY(); y -= noise.getCellHeight()) {
                if (density.compute(qx, y, qz) > 0.390625) {
                    level = y;
                    break;
                }
            }
        } finally {
            initial.offer(density);
        }
        surfaces.put(key, level);
        return level;
    }

    /** Final density at a point, for {@link #waterTop}. */
    @FunctionalInterface
    interface Density {
        double at(int x, int y, int z);
    }

    /**
     * The y of the highest water block of the water body that starts at {@code surface} (the first non-solid
     * block above the ground), or {@link StreamPlanner#NO_WATER} if that block is not water or the water is
     * deeper than {@link #MAX_DEPTH} (top unknown).
     */
    int waterTop(int x, int z, int surface, Density density) {
        if (!enabled) return StreamPlanner.NO_WATER;
        Aquifer aquifer = Aquifer.create(this, new ChunkPos(x >> 4, z >> 4), random.router(), random.aquiferRandom(),
                noise.minY(), noise.height(), picker);
        int top = StreamPlanner.NO_WATER;
        for (int y = surface; y <= surface + MAX_DEPTH; y++) {
            double d = density.at(x, y, z);
            if (d > 0) return top;
            BlockState state = aquifer.computeSubstance(new DensityFunction.SinglePointContext(x, y, z), d);
            if (state == null || !state.is(Blocks.WATER)) return top;
            top = y;
        }
        // Still water MAX_DEPTH blocks up: the top is unknown, so report none rather than a false surface (the
        // stream then floods the pit as dry ground, as before lakes were recognised).
        return StreamPlanner.NO_WATER;
    }
}
