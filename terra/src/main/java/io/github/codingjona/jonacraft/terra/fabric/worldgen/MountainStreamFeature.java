package io.github.codingjona.jonacraft.terra.fabric.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.codingjona.jonacraft.terra.StreamBanks;
import io.github.codingjona.jonacraft.terra.StreamColumns;
import io.github.codingjona.jonacraft.terra.StreamPlanner;
import io.github.codingjona.jonacraft.terra.fabric.RiverPebblesBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.BlockPos;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.material.Fluids;

/**
 * Writes the planned mountain streams (see {@link StreamPlanner}) into one chunk. Runs once per chunk with no
 * placement modifiers and writes only blocks of its own chunk, so it never touches a neighbour and the result
 * does not depend on generation order. Every stream is planned from noise heights by every chunk it crosses.
 *
 * <p>Per water column: a source block one below the planned surface on a gravel/clay/stone bed (in a tarn or at
 * a river mouth, sources from the ground up to the planned level), the ground above it opened, and at every step down a short falling/flowing water column like the one vanilla water
 * forms itself. Neighbouring dry columns get a bank at the water level wherever the ground is lower. The
 * placed water is already in its stable state, so no fluid ticks are scheduled.
 *
 * <p>Last, the bank columns get their decoration ({@link StreamBanks}: river pebbles, sedge, moss carpet) on the
 * ground just above the highest bank level, again only in this chunk and only on dry bank columns.
 */
public final class MountainStreamFeature extends Feature<MountainStreamFeature.Config> {
    /** Data-driven tuning, see {@link StreamPlanner.Params}; the sea level comes from the generator. */
    public record Config(int cellSize, float springChance, int minSpringY, int maxSpringY, int maxNodes,
            int minNodes, int minDrop) implements FeatureConfiguration {
        private static final Codec<Config> FIELDS = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(16, 1024).fieldOf("cell_size").forGetter(Config::cellSize),
                Codec.floatRange(0, 1).fieldOf("spring_chance").forGetter(Config::springChance),
                Codec.intRange(-64, 400).fieldOf("min_spring_y").forGetter(Config::minSpringY),
                Codec.intRange(-64, 400).fieldOf("max_spring_y").forGetter(Config::maxSpringY),
                Codec.intRange(2, 128).fieldOf("max_nodes").forGetter(Config::maxNodes),
                Codec.intRange(2, 128).fieldOf("min_nodes").forGetter(Config::minNodes),
                Codec.intRange(0, 256).fieldOf("min_drop").forGetter(Config::minDrop)
        ).apply(instance, Config::new));
        public static final Codec<Config> CODEC = FIELDS.validate(Config::validate);

        /**
         * Cross-field rules of {@link StreamPlanner.Params} (min not above max, cell size a multiple of the
         * lattice spacing) checked when the data pack loads, so a bad file is a load error and not an exception
         * in every chunk. The sea level does not take part in the rules.
         */
        private static DataResult<Config> validate(Config config) {
            try {
                config.params(63);
                return DataResult.success(config);
            } catch (IllegalArgumentException e) {
                return DataResult.error(() -> "Invalid mountain_stream config: " + e.getMessage());
            }
        }

        StreamPlanner.Params params(int seaLevel) {
            return new StreamPlanner.Params(cellSize, springChance, minSpringY, maxSpringY, maxNodes, minNodes,
                    minDrop, seaLevel);
        }
    }

    private static final int CLEARANCE = 4;
    /**
     * Distance kept from structure pieces, horizontally and vertically: the reach of the terrain adaptation
     * around structures (12 blocks). Must stay below 15 so the pieces near a chunk's border columns are
     * referenced by its 3x3 chunks.
     */
    static final int STRUCTURE_MARGIN = 12;
    /** Chunks between a column and the start chunk of a structure that keeps the stream away. */
    static final int START_REACH = 7;

    private final Block pebbles;
    private final Block sedge;

    /** @param pebbles the river pebbles block, @param sedge the sedge block (bank decoration) */
    public MountainStreamFeature(Block pebbles, Block sedge) {
        super(Config.CODEC);
        this.pebbles = pebbles;
        this.sedge = sedge;
    }

    @Override public boolean place(FeaturePlaceContext<Config> context) {
        if (!HighlandsOnly.applies(context.chunkGenerator())) return false;
        StreamCache cache = StreamCache.of(context.level().getLevel(), context.chunkGenerator(),
                context.config().params(context.chunkGenerator().getSeaLevel()));
        long start = System.nanoTime();
        try {
            return placeIn(context, cache);
        } finally {
            cache.chunkNanos.addAndGet(System.nanoTime() - start);
            cache.chunks.incrementAndGet();
        }
    }

    private boolean placeIn(FeaturePlaceContext<Config> context, StreamCache cache) {
        WorldGenLevel level = context.level();
        ChunkPos chunk = new ChunkPos(context.origin());
        int x0 = chunk.getMinBlockX(), z0 = chunk.getMinBlockZ(), x1 = chunk.getMaxBlockX(), z1 = chunk.getMaxBlockZ();

        // Planned water columns of this chunk plus a margin (banks, steps and source raises reach into the chunk).
        int m = StreamColumns.MARGIN;
        Map<Long, Integer> planned = new HashMap<>();
        Map<Long, Integer> floors = new HashMap<>();
        boolean own = false;
        for (StreamPlanner.Stream stream : cache.streamsIn(x0 - m, z0 - m, x1 + m, z1 + m)) {
            for (StreamPlanner.Column column : stream.columns()) {
                if (column.x() >= x0 - m && column.x() <= x1 + m && column.z() >= z0 - m && column.z() <= z1 + m) {
                    planned.merge(StreamPlanner.key(column.x(), column.z()), column.water(), Math::min);
                    floors.merge(StreamPlanner.key(column.x(), column.z()), column.floor(), Math::min);
                    if (column.x() >= x0 - 1 && column.x() <= x1 + 1 && column.z() >= z0 - 1 && column.z() <= z1 + 1) {
                        own = true;
                    }
                }
            }
        }
        if (!own) return false;

        // Which columns hold water and how high their steps reach is decided from the plan alone (see
        // StreamColumns), never from blocks found in the world, so chunks on both sides of a border agree.
        StreamColumns.Cold cold = (x, y, z) -> {
            BlockPos at = new BlockPos(x, y, z);
            return level.getBiome(at).value().coldEnoughToSnow(at);
        };
        StreamColumns.Plan plan = StreamColumns.plan(planned, floors, blocked(level, chunk), cold, x0, z0, x1, z1);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        plan.water().forEach((key, water) ->
                channel(level, pos, StreamPlanner.keyX(key), StreamPlanner.keyZ(key), water));
        plan.banks().forEach((key, levels) -> {
            for (int y : levels) bank(level, pos, StreamPlanner.keyX(key), y, StreamPlanner.keyZ(key));
        });
        StreamBanks.decorate(plan, planned.keySet()).forEach((key, decoration) -> {
            cache.bankPlanned.incrementAndGet();
            int x = StreamPlanner.keyX(key), z = StreamPlanner.keyZ(key);
            AtomicLong placed = decorate(level, pos, x, plan.banks().get(key).last(), z, decoration, cache);
            if (placed == null) cache.bankSkipped.incrementAndGet();
            else placed.incrementAndGet();
        });
        return !plan.water().isEmpty();
    }

    /**
     * Columns that must stay dry: within {@link #STRUCTURE_MARGIN} blocks of any structure piece whose height
     * range comes near the water. The margin covers the terrain the game reshapes around villages and similar
     * structures (the noise heights of the plan do not know that), and banks of an interrupted stream stay
     * outside every piece. Structure starts and their pieces are fixed by the seed before any feature runs, so
     * this is a pure function of position; pieces within the margin of a column of this chunk or its one-block
     * border all reference one of the 3x3 chunks around it, which every chunk on that border also reads.
     * <p>
     * A structure only counts for a column when its start chunk lies within {@link #START_REACH} chunks of the
     * column's chunk. The feature step can only read structure starts within eight chunks of the chunk it
     * generates, and a reference held by a neighbouring chunk may point nine chunks away; the rule depends on
     * the column alone, so every chunk that asks about a column gets the same answer and never reads outside
     * its region. Structures whose start is further away than that (rare: only the largest jigsaw structures
     * reach that far) do not keep streams away.
     */
    static StreamColumns.Blocked blocked(WorldGenLevel level, ChunkPos chunk) {
        Map<StructureStart, Long> starts = new IdentityHashMap<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                ChunkAccess holder = level.getChunk(chunk.x + dx, chunk.z + dz, ChunkStatus.STRUCTURE_REFERENCES);
                for (Map.Entry<Structure, LongSet> entry : holder.getAllReferences().entrySet()) {
                    for (long ref : entry.getValue()) {
                        int sx = ChunkPos.getX(ref);
                        int sz = ChunkPos.getZ(ref);
                        if (Math.max(Math.abs(sx - chunk.x), Math.abs(sz - chunk.z)) > START_REACH + 1) continue;
                        StructureStart start = level.getChunk(sx, sz, ChunkStatus.STRUCTURE_STARTS)
                                .getStartForStructure(entry.getKey());
                        if (start != null && start.isValid()) starts.put(start, ref);
                    }
                }
            }
        }
        List<BoundingBox> boxes = new ArrayList<>();
        List<Long> origins = new ArrayList<>();
        for (Map.Entry<StructureStart, Long> entry : starts.entrySet()) {
            for (StructurePiece piece : entry.getKey().getPieces()) {
                boxes.add(piece.getBoundingBox().inflatedBy(STRUCTURE_MARGIN));
                origins.add(entry.getValue());
            }
        }
        if (boxes.isEmpty()) return (x, z, water) -> false;
        return (x, z, water) -> {
            for (int i = 0; i < boxes.size(); i++) {
                BoundingBox box = boxes.get(i);
                if (x >= box.minX() && x <= box.maxX() && z >= box.minZ() && z <= box.maxZ()
                        && water - 1 <= box.maxY() && water + CLEARANCE >= box.minY()) {
                    long origin = origins.get(i);
                    if (Math.max(Math.abs(ChunkPos.getX(origin) - (x >> 4)),
                            Math.abs(ChunkPos.getZ(origin) - (z >> 4))) <= START_REACH) {
                        return true;
                    }
                }
            }
            return false;
        };
    }

    /**
     * One water column as {@link StreamColumns} decided it. Always written, whatever is there: trunks, fluids
     * or air above end the clearing but never cancel the water, because the neighbouring columns (possibly
     * generated in another chunk, earlier or later) rely on it.
     */
    private static void channel(WorldGenLevel level, BlockPos.MutableBlockPos pos, int x, int z, StreamColumns.Water water) {
        int y = water.level();
        int surface = water.source();
        int clearTo = surface;
        for (int above = surface + 1; above <= surface + CLEARANCE; above++) {
            BlockState state = level.getBlockState(pos.set(x, above, z));
            if (state.isAir() || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)
                    || !state.getFluidState().isEmpty()) {
                break;
            }
            clearTo = above;
        }
        // Bed: keep the water from draining into a cave and give soil beds a gravel/clay/stone floor.
        BlockState floor = level.getBlockState(pos.set(x, y - 1, z));
        if (floor.isAir() || floor.canBeReplaced() || !floor.getFluidState().isEmpty()) {
            level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
        } else {
            BlockState below = level.getBlockState(pos.set(x, y - 2, z));
            boolean supported = below.isSolid() && below.getFluidState().isEmpty();
            int hash = hash(x, z);
            BlockState bed = null;
            if (floor.is(BlockTags.DIRT) || floor.is(BlockTags.SAND) || floor.is(Blocks.SNOW_BLOCK)) {
                bed = hash % 10 < 6 && supported ? Blocks.GRAVEL.defaultBlockState()
                        : hash % 10 < 8 ? Blocks.CLAY.defaultBlockState() : Blocks.MOSSY_COBBLESTONE.defaultBlockState();
            } else if (floor.is(BlockTags.BASE_STONE_OVERWORLD) && hash % 10 < 3 && supported) {
                bed = Blocks.GRAVEL.defaultBlockState();
            }
            if (bed != null) level.setBlock(pos.set(x, y - 1, z), bed, 2);
        }
        // Below the bed: solid down to the lowest neighbour level, so a lower neighbour's source cannot run
        // sideways into a cave or overhang under this column.
        for (int below = water.bottom(); below <= y - 2; below++) {
            BlockState state = level.getBlockState(pos.set(x, below, z));
            if (state.isAir() || state.canBeReplaced() || !state.getFluidState().isEmpty()) {
                level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
            }
        }
        for (int above = surface + 1; above <= clearTo; above++) {
            level.setBlock(pos.set(x, above, z), Blocks.AIR.defaultBlockState(), 2);
        }
        for (int source = y; source <= surface; source++) {
            level.setBlock(pos.set(x, source, z), Blocks.WATER.defaultBlockState(), 2);
        }
        int top = water.top();
        if (water.capped()) {
            // A higher neighbour's surface may freeze: a packed ice ledge holds its water instead of a step
            // that would lose its source (packed ice does not melt). Elsewhere a mossy stone ledge stands where
            // a chain of source raises across level water was cut off.
            BlockState ledge = water.ice() ? Blocks.PACKED_ICE.defaultBlockState() : Blocks.MOSSY_COBBLESTONE.defaultBlockState();
            for (int cap = surface + 1; cap <= top; cap++) {
                level.setBlock(pos.set(x, cap, z), ledge, 2);
            }
            return;
        }
        // Step down from a higher neighbour: what vanilla water forms by itself there, a flowing cell at the
        // upper level and falling water below it; none of it spreads sideways, so it needs no banks.
        for (int step = surface + 1; step <= top; step++) {
            BlockState state = step == top
                    ? Fluids.WATER.getFlowing(7, false).createLegacyBlock()
                    : Fluids.WATER.getFlowing(8, true).createLegacyBlock();
            level.setBlock(pos.set(x, step, z), state, 2);
        }
    }

    /** Makes sure the dry column next to water at {@code y} holds it: fills air or plants with ground. */
    private static void bank(WorldGenLevel level, BlockPos.MutableBlockPos pos, int x, int y, int z) {
        BlockState at = level.getBlockState(pos.set(x, y, z));
        if (!at.getFluidState().isEmpty() || (at.isSolid() && !at.canBeReplaced())) return;
        int ground = y - 1;
        BlockState material = null;
        for (; ground >= y - 4; ground--) {
            BlockState state = level.getBlockState(pos.set(x, ground, z));
            if (state.isSolid() && !state.canBeReplaced() && state.getFluidState().isEmpty()) {
                material = state;
                break;
            }
        }
        if (material == null) {
            level.setBlock(pos.set(x, y, z), Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 2);
            return;
        }
        boolean grassy = material.is(Blocks.GRASS_BLOCK) || material.is(Blocks.PODZOL) || material.is(Blocks.MYCELIUM);
        if (material.getBlock() instanceof FallingBlock || material.is(Blocks.SNOW_BLOCK)
                || material.is(Blocks.POWDER_SNOW) || material.hasBlockEntity()) {
            material = Blocks.STONE.defaultBlockState();
        }
        if (grassy) level.setBlock(pos.set(x, ground, z), Blocks.DIRT.defaultBlockState(), 2);
        for (int fill = ground + 1; fill <= y; fill++) {
            BlockState state = grassy ? (fill == y ? material : Blocks.DIRT.defaultBlockState()) : material;
            level.setBlock(pos.set(x, fill, z), state, 2);
        }
    }

    /**
     * Places one bank decoration on the ground that ends at the bank level {@code top} (or one block higher) under
     * open air; returns the counter of what was placed, or null when the column has no such ground or the
     * decoration would not survive there. Sedge that cannot root (stone) becomes a single pebble.
     */
    private AtomicLong decorate(WorldGenLevel level, BlockPos.MutableBlockPos pos, int x, int top, int z,
                                       StreamBanks.Decoration decoration, StreamCache cache) {
        int at = -1;
        for (int ground = top; ground <= top + 1; ground++) {
            BlockState below = level.getBlockState(pos.set(x, ground, z));
            if (!below.isFaceSturdy(level, pos, Direction.UP) || !below.getFluidState().isEmpty()) continue;
            if (free(level.getBlockState(pos.set(x, ground + 1, z)))) {
                at = ground + 1;
                break;
            }
        }
        if (at < 0) return null;
        pos.set(x, at, z);
        BlockState old = level.getBlockState(pos);
        BlockState state;
        AtomicLong counter;
        switch (decoration.kind()) {
            case SEDGE -> {
                state = sedge.defaultBlockState();
                counter = cache.bankSedge;
                if (!state.canSurvive(level, pos)) {
                    state = pebbles.defaultBlockState();
                    counter = cache.bankPebbles;
                }
            }
            case MOSS -> {
                state = Blocks.MOSS_CARPET.defaultBlockState();
                counter = cache.bankMoss;
            }
            default -> {
                state = pebbles.defaultBlockState().setValue(
                        RiverPebblesBlock.PEBBLES, decoration.count());
                counter = cache.bankPebbles;
            }
        }
        if (!state.canSurvive(level, pos)) return null;
        if (old.getBlock() instanceof net.minecraft.world.level.block.DoublePlantBlock) {
            // free() accepts only the lower half; its upper half would float.
            level.setBlock(pos.above(), Blocks.AIR.defaultBlockState(), 2);
        }
        level.setBlock(pos, state, 2);
        return counter;
    }

    /**
     * A bank cell is free when it is air or a replaceable plant without fluid (grass, fern, the lower half of tall
     * grass). Plants count as free because a neighbouring chunk's vegetation may write into this chunk before or
     * after the streams step depending on generation order; treating them like air keeps the bank decoration
     * independent of that order (the grass patches need air, so they never overwrite a placed decoration).
     */
    private static boolean free(BlockState state) {
        if (state.isAir()) return true;
        if (!state.canBeReplaced() || !state.getFluidState().isEmpty() || state.hasBlockEntity()) return false;
        if (state.getBlock() instanceof net.minecraft.world.level.block.DoublePlantBlock) {
            return state.getValue(net.minecraft.world.level.block.DoublePlantBlock.HALF)
                    == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER;
        }
        return state.is(BlockTags.REPLACEABLE_BY_TREES) || state.is(BlockTags.FLOWERS);
    }

    private static int hash(int x, int z) {
        int h = x * 0x45D9F3B ^ z * 0x119DE1F3;
        h ^= h >>> 16;
        h *= 0x45D9F3B;
        h ^= h >>> 16;
        return h & 0x7FFFFFFF;
    }
}
