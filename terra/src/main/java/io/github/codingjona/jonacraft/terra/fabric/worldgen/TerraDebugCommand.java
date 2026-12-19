package io.github.codingjona.jonacraft.terra.fabric.worldgen;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import io.github.codingjona.jonacraft.terra.StreamPlanner;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.Fluids;

/**
 * Operator-only measuring tools for the Highlands features (permission level 2), used by headless test runs:
 * {@code /jonacraft_terra streams [radius]} lists planned streams near the caller and how many of their
 * centre columns in loaded chunks really hold water; {@code /jonacraft_terra heights [points]} compares the
 * fast stream height sampler with the vanilla noise column; {@code /jonacraft_terra crystals [chunks]} counts the
 * cave crystal clusters in loaded chunks by size and facing; {@code /jonacraft_terra valley [chunks]} surveys the
 * floodplain biome, alders, valley plants and bank decoration in loaded chunks. They only read; none loads a chunk.
 */
public final class TerraDebugCommand {
    private TerraDebugCommand() {}

    /**
     * Argument caps: everything runs on the server thread. 256 vanilla height columns take about 1.2 s; a
     * 256-block stream radius plans at most 17 x 17 spring cells, and planning stops at {@link #BUDGET_NANOS}.
     */
    static final int MAX_RADIUS = 256;
    static final int MAX_POINTS = 256;
    static final int MAX_CHUNKS = 16;
    private static final long BUDGET_NANOS = 5_000_000_000L;
    /**
     * {@code streamtune} caps: a wider radius than the listings (it only plans, nothing is listed per stream),
     * basin bounds at most a few times the shipped ones, steps at the codec's limit, and a 20 s planning budget.
     */
    static final int TUNE_MAX_RADIUS = 2048;
    static final int TUNE_MAX_RISE = 64;
    static final int TUNE_MAX_FLOOD = 8192;
    static final int TUNE_MAX_FLOOD_RADIUS = 64;
    static final int TUNE_MAX_ESCAPES = 64;
    static final int TUNE_MAX_NODES = 128;
    private static final long TUNE_BUDGET_NANOS = 20_000_000_000L;

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, Collection<Block> crystals) {
        dispatcher.register(Commands.literal("jonacraft_terra").requires(source -> source.hasPermission(2))
                .then(Commands.literal("streams")
                        .executes(context -> streams(context, 256))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(16, MAX_RADIUS))
                                .executes(context -> streams(context, IntegerArgumentType.getInteger(context, "radius")))))
                .then(Commands.literal("heights")
                        .executes(context -> heights(context, 256))
                        .then(Commands.argument("points", IntegerArgumentType.integer(1, MAX_POINTS))
                                .executes(context -> heights(context, IntegerArgumentType.getInteger(context, "points")))))
                .then(Commands.literal("streamcheck")
                        .then(Commands.literal("start")
                                .executes(context -> streamCheckStart(context, 200))
                                .then(Commands.argument("radius", IntegerArgumentType.integer(16, MAX_RADIUS))
                                        .executes(context -> streamCheckStart(context,
                                                IntegerArgumentType.getInteger(context, "radius")))))
                        .then(Commands.literal("result").executes(TerraDebugCommand::streamCheckResult)))
                .then(Commands.literal("streamtune")
                        .then(Commands.argument("values", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                                .executes(context -> streamTune(context,
                                        com.mojang.brigadier.arguments.StringArgumentType.getString(context, "values")))))
                .then(Commands.literal("crystals")
                        .executes(context -> crystals(context, crystals, 8))
                        .then(Commands.argument("chunks", IntegerArgumentType.integer(0, MAX_CHUNKS))
                                .executes(context -> crystals(context, crystals,
                                        IntegerArgumentType.getInteger(context, "chunks")))))
                .then(Commands.literal("valley")
                        .executes(context -> valley(context, 8))
                        .then(Commands.argument("chunks", IntegerArgumentType.integer(0, MAX_CHUNKS))
                                .executes(context -> valley(context,
                                        IntegerArgumentType.getInteger(context, "chunks"))))));
    }

    private static void say(CommandContext<CommandSourceStack> context, String line) {
        context.getSource().sendSuccess(() -> Component.literal(line), false);
    }

    /** The stream cache of the caller's level; created from the registered configuration if no chunk was generated yet. */
    private static StreamCache cache(CommandContext<CommandSourceStack> context) {
        ServerLevel level = context.getSource().getLevel();
        StreamCache cache = StreamCache.current(level);
        if (cache != null) return cache;
        var generator = level.getChunkSource().getGenerator();
        var configured = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE)
                .get(io.github.codingjona.jonacraft.terra.fabric.JonaCraftTerra.id(
                        io.github.codingjona.jonacraft.terra.TerraIds.STREAM_FEATURE));
        if (!HighlandsOnly.applies(generator) || configured == null
                || !(configured.config() instanceof MountainStreamFeature.Config config)) {
            context.getSource().sendFailure(Component.literal("No streams in this level (not Highlands?)"));
            return null;
        }
        return StreamCache.of(level, generator, config.params(generator.getSeaLevel()));
    }

    private static int heights(CommandContext<CommandSourceStack> context, int points) {
        StreamCache cache = cache(context);
        if (cache == null) return 0;
        BlockPos at = BlockPos.containing(context.getSource().getPosition());
        say(context, cache.compare(at.getX(), at.getZ(), points));
        return 1;
    }

    /** Cells recorded by {@code streamcheck start}, compared by {@code streamcheck result}. */
    private static Map<BlockPos, BlockState> snapshot = Map.of();
    /** Planned water level per column (lowest of overlapping streams) at {@code streamcheck start}. */
    private static Map<Long, Integer> plannedSnapshot = Map.of();

    /**
     * Stability check: records every block from one below to six above the water level in every column of the
     * streams near the caller and in their four neighbours (only where the column's chunk and its eight
     * neighbours are loaded and ticking, so the stream there is complete), then schedules a fluid tick for
     * every fluid among them, as a neighbour update would. {@code streamcheck result} later lists what changed.
     */
    private static int streamCheckStart(CommandContext<CommandSourceStack> context, int radius) {
        StreamCache cache = cache(context);
        if (cache == null) return 0;
        ServerLevel level = context.getSource().getLevel();
        BlockPos at = BlockPos.containing(context.getSource().getPosition());
        Map<BlockPos, BlockState> cells = new java.util.HashMap<>();
        int columns = 0, skipped = 0;
        StreamCache.Found found = cache.streamsIn(at.getX() - radius, at.getZ() - radius,
                at.getX() + radius, at.getZ() + radius, System.nanoTime() + BUDGET_NANOS);
        if (!found.complete()) say(context, "streamcheck: planning budget used up, only part of the area checked");
        Map<Long, Integer> planned = new java.util.HashMap<>();
        for (StreamPlanner.Stream stream : found.streams()) {
            for (StreamPlanner.Column column : stream.columns()) {
                planned.merge(StreamPlanner.key(column.x(), column.z()), column.water(), Math::min);
            }
        }
        plannedSnapshot = planned;
        for (StreamPlanner.Stream stream : found.streams()) {
            for (StreamPlanner.Column column : stream.columns()) {
                if (Math.abs(column.x() - at.getX()) > radius || Math.abs(column.z() - at.getZ()) > radius) continue;
                if (!complete(level, column.x(), column.z())) {
                    skipped++;
                    continue;
                }
                columns++;
                for (int[] offset : new int[][] {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    for (int y = column.floor() - 1; y <= column.water() + 6; y++) {
                        BlockPos pos = new BlockPos(column.x() + offset[0], y, column.z() + offset[1]);
                        cells.putIfAbsent(pos, level.getBlockState(pos));
                    }
                }
            }
        }
        int ticks = 0;
        for (Map.Entry<BlockPos, BlockState> cell : cells.entrySet()) {
            var fluid = cell.getValue().getFluidState();
            if (fluid.isEmpty()) continue;
            level.scheduleTick(cell.getKey(), fluid.getType(), 1);
            ticks++;
        }
        snapshot = cells;
        say(context, String.format("streamcheck: %d stream columns (%d skipped, chunks not all ticking), %d cells"
                + " recorded, %d fluid ticks scheduled", columns, skipped, cells.size(), ticks));
        return columns;
    }

    private static boolean complete(ServerLevel level, int x, int z) {
        int cx = SectionPos.blockToSectionCoord(x), cz = SectionPos.blockToSectionCoord(z);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (level.getChunkSource().getChunkNow(cx + dx, cz + dz) == null
                        || !level.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(cx + dx, cz + dz))) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The column's chunk and its eight neighbours are loaded (reading their structures loads nothing). */
    private static boolean loadedAround(ServerLevel level, int x, int z) {
        int cx = SectionPos.blockToSectionCoord(x), cz = SectionPos.blockToSectionCoord(z);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (level.getChunkSource().getChunkNow(cx + dx, cz + dz) == null) return false;
            }
        }
        return true;
    }

    private static int streamCheckResult(CommandContext<CommandSourceStack> context) {
        ServerLevel level = context.getSource().getLevel();
        int changed = 0, water = 0, leafy = 0;
        Map<String, Integer> kinds = new TreeMap<>();
        String first = null;
        for (Map.Entry<BlockPos, BlockState> cell : snapshot.entrySet()) {
            if (cell.getValue().getFluidState().is(Fluids.WATER)) water++;
            BlockState now = level.getBlockState(cell.getKey());
            if (now == cell.getValue()) continue;
            changed++;
            if (nearLeaves(level, cell.getKey())) leafy++;
            kinds.merge(cell.getValue() + " -> " + now, 1, Integer::sum);
            if (first == null) first = cell.getKey().toShortString();
            if (changed <= 24) {
                BlockPos pos = cell.getKey();
                StringBuilder near = new StringBuilder();
                for (int[] side : new int[][] {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    Integer plannedLevel = plannedSnapshot.get(StreamPlanner.key(pos.getX() + side[0], pos.getZ() + side[1]));
                    near.append(' ').append(plannedLevel == null ? "-" : plannedLevel.toString());
                }
                say(context, String.format("  changed %s: %s -> %s; planned here/E/W/S/N:%s", pos.toShortString(),
                        cell.getValue(), now, near));
                if (changed <= 8) {
                    StringBuilder stacks = new StringBuilder("    recorded y" + (pos.getY() - 3) + ".." + (pos.getY() + 3) + " here/E/W/S/N:");
                    for (int[] side : new int[][] {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        stacks.append(' ');
                        for (int y = pos.getY() - 3; y <= pos.getY() + 3; y++) {
                            BlockPos p = new BlockPos(pos.getX() + side[0], y, pos.getZ() + side[1]);
                            BlockState then = snapshot.get(p);
                            stacks.append(code(then == null ? level.getBlockState(p) : then)).append(then == null ? "*" : "");
                            if (y < pos.getY() + 3) stacks.append(',');
                        }
                    }
                    say(context, stacks.toString());
                }
            }
        }
        say(context, String.format("streamcheck result: %d of %d recorded cells changed (%d were water; %d of the"
                        + " changed cells have tree leaves within one block)%s%s",
                changed, snapshot.size(), water, leafy, first == null ? "" : ", first at " + first,
                kinds.isEmpty() ? "" : ": " + kinds));
        return changed;
    }

    /**
     * Leaves in the 3x3x3 cube around a cell. Trees decorate after the streams (and neighbouring chunks decorate
     * later still), and their leaves replace flowing water or turn a source into waterlogged leaves, which
     * vanilla fluids then react to; the result line counts such cells separately.
     */
    private static boolean nearLeaves(ServerLevel level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
            if (level.getBlockState(p).is(net.minecraft.tags.BlockTags.LEAVES)) return true;
        }
        return false;
    }

    /** Short block code for {@code streamcheck result}: S source, F1..F7 flowing, D falling, a air, else the id. */
    private static String code(BlockState state) {
        var fluid = state.getFluidState();
        if (state.isAir()) return "a";
        if (!fluid.isEmpty() && state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) {
            if (fluid.isSource()) return "S";
            int value = state.getValue(net.minecraft.world.level.block.LiquidBlock.LEVEL);
            return value >= 8 ? "D" : "F" + value;
        }
        String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return fluid.isEmpty() ? id : id + "~";
    }

    private static int streams(CommandContext<CommandSourceStack> context, int radius) {
        try {
            return listStreams(context, radius);
        } catch (RuntimeException e) {
            StackTraceElement[] trace = e.getStackTrace();
            context.getSource().sendFailure(Component.literal("streams failed: " + e
                    + (trace.length > 0 ? " at " + trace[0] : "")));
            return 0;
        }
    }

    private static int listStreams(CommandContext<CommandSourceStack> context, int radius) {
        StreamCache cache = cache(context);
        ServerLevel level = context.getSource().getLevel();
        if (cache == null) return 0;
        BlockPos at = BlockPos.containing(context.getSource().getPosition());
        StreamCache.Found found = cache.streamsIn(at.getX() - radius, at.getZ() - radius,
                at.getX() + radius, at.getZ() + radius, System.nanoTime() + BUDGET_NANOS);
        if (!found.complete()) say(context, "streams: planning budget used up, the list is incomplete");
        List<StreamPlanner.Stream> streams = found.streams().stream()
                .filter(s -> Math.abs(s.springX() - at.getX()) <= radius && Math.abs(s.springZ() - at.getZ()) <= radius)
                .toList();
        long samples = cache.samples.get();
        say(context, String.format("streams: %d springs within %d of %d %d; noise samples %d, %.3f ms each",
                streams.size(), radius, at.getX(), at.getZ(), samples,
                samples == 0 ? 0.0 : cache.sampleNanos.get() / 1e6 / samples));
        Map<String, Integer> ends = new TreeMap<>();
        int tarns = 0, notches = 0;
        StreamPlanner.Stream longest = null, deepest = null;
        for (StreamPlanner.Stream stream : streams) {
            ends.merge(stream.end().name(), 1, Integer::sum);
            tarns += stream.tarns();
            notches += stream.notches();
            if (longest == null || stream.centre() > longest.centre()) longest = stream;
            if (deepest == null || drop(stream) > drop(deepest)) deepest = stream;
        }
        say(context, String.format("streams summary: ends %s; %d tarns, %d notches/flats crossed; longest %s;"
                + " largest drop %s", ends, tarns, notches, describe(longest), describe(deepest)));
        long plans = cache.plans.get(), chunks = cache.chunks.get(), streamPlans = cache.streamPlans.get();
        say(context, String.format("streams cost: %d spring cells planned, %.3f ms each; %d chunks written,"
                        + " %.3f ms per chunk (planning included)", plans,
                plans == 0 ? 0.0 : cache.planNanos.get() / 1e6 / plans, chunks,
                chunks == 0 ? 0.0 : cache.chunkNanos.get() / 1e6 / chunks));
        say(context, String.format("streams profile: %d plans gave a stream (%.0f lattice points each), %d did not"
                        + " (%.1f points each); %d noise samples for %d lattice lookups (%.0f %% computed),"
                        + " %.1f density evaluations per sample", streamPlans,
                streamPlans == 0 ? 0.0 : cache.streamPoints.get() / (double) streamPlans, plans - streamPlans,
                plans == streamPlans ? 0.0 : cache.otherPoints.get() / (double) (plans - streamPlans), samples,
                cache.streamPoints.get() + cache.otherPoints.get(),
                100.0 * samples / Math.max(1, cache.streamPoints.get() + cache.otherPoints.get()),
                samples == 0 ? 0.0 : cache.evaluations.get() / (double) samples));
        long lakeQueries = cache.lakeQueries.get();
        say(context, String.format("streams lakes: %d pit columns asked for surface water during planning, %d had"
                        + " water above sea level, %.3f ms each", lakeQueries, cache.lakeFound.get(),
                lakeQueries == 0 ? 0.0 : cache.lakeNanos.get() / 1e6 / lakeQueries));
        // The lake check asks for planned columns, which may plan more cells: only when the budget was not used up.
        if (found.complete()) lakeCheck(context, cache, level, at, radius);
        else say(context, "lake check skipped (planning budget used up)");
        int result = 0;
        for (StreamPlanner.Stream stream : streams) {
            StreamPlanner.Column mouth = stream.mouth();
            int loaded = 0, wet = 0;
            Map<String, Integer> dry = new TreeMap<>();
            StringBuilder profile = new StringBuilder();
            for (int i = 0; i < stream.centre(); i++) {
                StreamPlanner.Column column = stream.columns().get(i);
                if (i % Math.max(1, stream.centre() / 12) == 0 || i == stream.centre() - 1) {
                    profile.append(' ').append(column.water());
                }
                if (level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(column.x()),
                        SectionPos.blockToSectionCoord(column.z())) == null) {
                    continue;
                }
                loaded++;
                BlockPos pos = new BlockPos(column.x(), column.water(), column.z());
                if (level.getFluidState(pos).is(Fluids.WATER)) {
                    wet++;
                } else if (loadedAround(level, column.x(), column.z()) && MountainStreamFeature.blocked(level,
                        new net.minecraft.world.level.ChunkPos(pos)).test(column.x(), column.z(), column.water())) {
                    dry.merge("near a structure", 1, Integer::sum);
                } else {
                    int surface = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,
                            column.x(), column.z());
                    dry.merge(level.getBlockState(pos).getBlock().builtInRegistryHolder().key().location().getPath()
                            + (surface - 1 - column.water() >= 0 ? " +" + (surface - 1 - column.water()) : " " + (surface - 1 - column.water())),
                            1, Integer::sum);
                }
            }
            if (loaded > 0 && wet * 10 >= loaded * 8) result++;
            say(context, String.format("spring %d %d %d -> mouth %d %d %d (%s): %d columns on the centre line,"
                            + " %d in all, drop %d, %d tarns, %d notches; loaded %d, water %d; levels%s",
                    stream.springX(), stream.springY(), stream.springZ(), mouth.x(), mouth.water(), mouth.z(),
                    stream.end(), stream.centre(), stream.columns().size(), stream.springY() - mouth.water(),
                    stream.tarns(), stream.notches(),
                    loaded, wet, profile));
            if (!dry.isEmpty()) say(context, "  dry columns (block at the water level, top block above it): " + dry);
        }
        return result;
    }

    /**
     * How well the lake probe matches the generated world: on a 16-block lattice grid of loaded chunks, the probe's
     * surface water against the water the world has on its ground above sea level (columns of planned streams
     * skipped, their water is the feature's).
     */
    private static void lakeCheck(CommandContext<CommandSourceStack> context, StreamCache cache, ServerLevel level,
            BlockPos at, int radius) {
        int sea = cache.params().seaLevel();
        int points = 0, both = 0, exact = 0, near = 0, falsePositive = 0, missed = 0;
        String firstMiss = null, firstFalse = null, firstOff = null;
        for (int x = Math.floorDiv(at.getX() - radius, 16) * 16; x <= at.getX() + radius; x += 16) {
            for (int z = Math.floorDiv(at.getZ() - radius, 16) * 16; z <= at.getZ() + radius; z += 16) {
                if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null || cache.plannedColumn(x, z)) continue;
                points++;
                int predicted = cache.lakeLevel(x, z);
                int surface = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z);
                int floor = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, x, z);
                boolean water = surface > floor && surface - 1 > sea
                        && level.getFluidState(new BlockPos(x, surface - 1, z)).is(Fluids.WATER);
                int actual = water ? surface - 1 : StreamPlanner.NO_WATER;
                boolean predictedLake = predicted != StreamPlanner.NO_WATER && predicted > sea;
                if (predictedLake && water) {
                    both++;
                    if (predicted == actual) exact++;
                    else if (Math.abs(predicted - actual) <= 1) near++;
                    else if (firstOff == null) firstOff = x + " " + z + " probe " + predicted + " world " + actual;
                } else if (predictedLake) {
                    falsePositive++;
                    if (firstFalse == null) firstFalse = x + " " + z + " probe " + predicted + " world surface " + (surface - 1);
                } else if (water) {
                    missed++;
                    if (firstMiss == null) firstMiss = x + " " + z + " world water " + floor + ".." + (surface - 1);
                }
            }
        }
        say(context, String.format("lake check: %d grid columns; world and probe both see surface water above sea"
                        + " level at %d (%d same top, %d within one block); probe only %d (first: %s); world only %d"
                        + " (first: %s); first other mismatch: %s", points, both, exact, near, falsePositive,
                firstFalse, missed, firstMiss, firstOff));
        // The pit columns where planning found water: does the generated world have that water?
        int asked = 0, wet = 0, same = 0, close = 0;
        Map<String, Integer> other = new TreeMap<>();
        for (int[] sample : cache.lakeSamples) {
            int x = sample[0], z = sample[1], top = sample[2];
            if (Math.abs(x - at.getX()) > radius || Math.abs(z - at.getZ()) > radius
                    || level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null || cache.plannedColumn(x, z)) {
                continue;
            }
            asked++;
            int surface = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z);
            BlockState state = level.getBlockState(new BlockPos(x, top, z));
            if (level.getFluidState(new BlockPos(x, top, z)).is(Fluids.WATER)) {
                wet++;
                if (surface - 1 == top) same++;
                else if (Math.abs(surface - 1 - top) <= 1) close++;
                else other.merge("water, world top " + (surface - 1 - top), 1, Integer::sum);
            } else {
                other.merge(code(state) + ", world top " + (surface - 1 - top), 1, Integer::sum);
            }
        }
        say(context, String.format("lake check at planning pits: %d columns where the probe found water above sea"
                + " level are loaded; the world has water at the probe's top at %d (top the same at %d, within one"
                + " block at %d); else (block at the probe's top, world top minus probe top): %s", asked, wet, same,
                close, other));
    }

    /**
     * Tuning experiment: "radius maxRise maxFlood floodRadius maxEscapes maxNodes" plans every spring cell whose
     * spring lies within the radius again with these bounds (nothing is cached or written) and reports the ends.
     */
    private static int streamTune(CommandContext<CommandSourceStack> context, String values) {
        StreamCache cache = cache(context);
        if (cache == null) return 0;
        try {
            String[] parts = values.trim().split("\\s+");
            if (parts.length != 6) throw new IllegalArgumentException("expected 6 numbers: radius maxRise maxFlood floodRadius maxEscapes maxNodes");
            int radius = capped(parts[0], "radius", 16, TUNE_MAX_RADIUS);
            StreamPlanner.Bounds bounds = new StreamPlanner.Bounds(capped(parts[1], "maxRise", 0, TUNE_MAX_RISE),
                    capped(parts[2], "maxFlood", 1, TUNE_MAX_FLOOD), capped(parts[3], "floodRadius", 1, TUNE_MAX_FLOOD_RADIUS),
                    capped(parts[4], "maxEscapes", 0, TUNE_MAX_ESCAPES));
            StreamPlanner.Params p = cache.params();
            StreamPlanner.Params params = new StreamPlanner.Params(p.cellSize(), p.springChance(), p.minSpringY(),
                    p.maxSpringY(), capped(parts[5], "maxNodes", p.minNodes(), TUNE_MAX_NODES), p.minNodes(), p.minDrop(),
                    p.seaLevel());
            BlockPos at = BlockPos.containing(context.getSource().getPosition());
            say(context, "streamtune " + values + ": " + cache.tune(at.getX() - radius, at.getZ() - radius,
                    at.getX() + radius, at.getZ() + radius, params, bounds, System.nanoTime() + TUNE_BUDGET_NANOS));
            return 1;
        } catch (RuntimeException e) {
            context.getSource().sendFailure(Component.literal("streamtune failed: " + e));
            return 0;
        }
    }

    private static int capped(String value, String name, int min, int max) {
        int parsed = Integer.parseInt(value);
        if (parsed < min || parsed > max) {
            throw new IllegalArgumentException(name + " must lie between " + min + " and " + max + ", got " + parsed);
        }
        return parsed;
    }

    private static int drop(StreamPlanner.Stream stream) {
        return stream.springY() - stream.mouth().water();
    }

    private static String describe(StreamPlanner.Stream stream) {
        if (stream == null) return "-";
        return String.format("%d centre columns, drop %d (%s, spring %d %d %d)", stream.centre(), drop(stream),
                stream.end(), stream.springX(), stream.springY(), stream.springZ());
    }

    private static int crystals(CommandContext<CommandSourceStack> context, Collection<Block> crystals, int chunks) {
        ServerLevel level = context.getSource().getLevel();
        BlockPos at = BlockPos.containing(context.getSource().getPosition());
        int cx = SectionPos.blockToSectionCoord(at.getX()), cz = SectionPos.blockToSectionCoord(at.getZ());
        Map<String, Integer> counts = new TreeMap<>();
        int loadedChunks = 0, total = 0;
        String first = null;
        for (int x = cx - chunks; x <= cx + chunks; x++) {
            for (int z = cz - chunks; z <= cz + chunks; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                loadedChunks++;
                LevelChunkSection[] sections = chunk.getSections();
                for (int s = 0; s < sections.length; s++) {
                    LevelChunkSection section = sections[s];
                    if (section.hasOnlyAir() || !section.maybeHas(state -> crystals.contains(state.getBlock()))) continue;
                    for (int i = 0; i < 4096; i++) {
                        BlockState state = section.getBlockState(i & 15, i >> 8 & 15, i >> 4 & 15);
                        if (!crystals.contains(state.getBlock())) continue;
                        total++;
                        String name = state.getBlock().builtInRegistryHolder().key().location().getPath();
                        counts.merge(name, 1, Integer::sum);
                        counts.merge("facing=" + state.getValue(AmethystClusterBlock.FACING).getSerializedName(), 1,
                                Integer::sum);
                        if (first == null) {
                            first = (x * 16 + (i & 15)) + " " + (level.getSectionYFromSectionIndex(s) * 16
                                    + (i >> 8 & 15)) + " " + (z * 16 + (i >> 4 & 15));
                        }
                    }
                }
            }
        }
        say(context, String.format("crystals: %d in %d loaded chunks (%.2f per chunk); first at %s; %s",
                total, loadedChunks, loadedChunks == 0 ? 0.0 : total / (double) loadedChunks, first, counts));
        return total;
    }

    /**
     * Floodplain and stream bank survey in the loaded chunks within {@code chunks} chunks of the caller (nothing
     * is loaded; the survey stops after the 5 s budget and says so): surface biome per 4x4 column (the biome stored in the chunk at the surface height), alder trees
     * (upright alder logs on soil) inside and outside the floodplain, the valley plants, river pebbles and moss
     * carpets, and the bank decoration counters of the stream feature since the server started.
     */
    private static int valley(CommandContext<CommandSourceStack> context, int chunks) {
        ServerLevel level = context.getSource().getLevel();
        BlockPos at = BlockPos.containing(context.getSource().getPosition());
        int cx = SectionPos.blockToSectionCoord(at.getX()), cz = SectionPos.blockToSectionCoord(at.getZ());
        String flood = io.github.codingjona.jonacraft.terra.TerraIds.id(io.github.codingjona.jonacraft.terra.TerraIds.FLOODPLAIN);
        Block alderLog = block(io.github.codingjona.jonacraft.terra.TerraIds.ALDER.log());
        Map<Block, String> counted = new java.util.LinkedHashMap<>();
        counted.put(block(io.github.codingjona.jonacraft.terra.TerraIds.ALDER_LEAVES), "alder_leaves");
        for (String plant : io.github.codingjona.jonacraft.terra.TerraIds.VALLEY_PLANTS) counted.put(block(plant), plant);
        counted.put(block(io.github.codingjona.jonacraft.terra.TerraIds.RIVER_PEBBLES), "river_pebbles");
        counted.put(net.minecraft.world.level.block.Blocks.MOSS_CARPET, "moss_carpet");
        Map<String, Integer> biomes = new TreeMap<>();
        Map<String, Integer> blocks = new java.util.LinkedHashMap<>();
        Map<String, Integer> inFlood = new java.util.LinkedHashMap<>();
        int loaded = 0, columns = 0, floodColumns = 0, trees = 0, floodTrees = 0;
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        long deadline = System.nanoTime() + BUDGET_NANOS;
        boolean complete = true;
        for (int x = cx - chunks; x <= cx + chunks && complete; x++) {
            for (int z = cz - chunks; z <= cz + chunks; z++) {
                if (System.nanoTime() > deadline) {
                    complete = false;
                    break;
                }
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                loaded++;
                boolean[] floodQuart = new boolean[16];
                for (int q = 0; q < 16; q++) {
                    int bx = x * 16 + (q & 3) * 4 + 2, bz = z * 16 + (q >> 2) * 4 + 2;
                    int top = chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,
                            bx & 15, bz & 15);
                    String biome = chunk.getNoiseBiome(bx >> 2, top >> 2, bz >> 2).unwrapKey()
                            .map(key -> key.location().toString()).orElse("?");
                    biomes.merge(biome, 1, Integer::sum);
                    columns++;
                    if (biome.equals(flood)) {
                        floodQuart[q] = true;
                        floodColumns++;
                        minX = Math.min(minX, bx);
                        maxX = Math.max(maxX, bx);
                        minZ = Math.min(minZ, bz);
                        maxZ = Math.max(maxZ, bz);
                    }
                }
                LevelChunkSection[] sections = chunk.getSections();
                for (int s = 0; s < sections.length; s++) {
                    LevelChunkSection section = sections[s];
                    if (section.hasOnlyAir() || !section.maybeHas(state -> state.is(alderLog)
                            || counted.containsKey(state.getBlock()))) continue;
                    int baseY = level.getSectionYFromSectionIndex(s) * 16;
                    for (int i = 0; i < 4096; i++) {
                        int lx = i & 15, ly = i >> 8 & 15, lz = i >> 4 & 15;
                        BlockState state = section.getBlockState(lx, ly, lz);
                        boolean inside = floodQuart[(lx >> 2) + (lz >> 2) * 4];
                        String name = counted.get(state.getBlock());
                        if (name != null) {
                            blocks.merge(name, 1, Integer::sum);
                            if (inside) inFlood.merge(name, 1, Integer::sum);
                        } else if (state.is(alderLog)) {
                            blocks.merge("alder_log", 1, Integer::sum);
                            if (inside) inFlood.merge("alder_log", 1, Integer::sum);
                            if (state.getValue(
                                net.minecraft.world.level.block.RotatedPillarBlock.AXIS) == net.minecraft.core.Direction.Axis.Y
                                && chunk.getBlockState(pos.set(x * 16 + lx, baseY + ly - 1, z * 16 + lz))
                                        .is(net.minecraft.tags.BlockTags.DIRT)) {
                                trees++;
                                if (inside) floodTrees++;
                            }
                        }
                    }
                }
            }
        }
        if (!complete) say(context, "valley: time budget used up, only part of the area surveyed");
        String box = floodColumns == 0 ? "none" : String.format("x %d..%d, z %d..%d", minX, maxX, minZ, maxZ);
        say(context, String.format("valley: %d loaded chunks within %d chunks of %d %d; floodplain %d of %d surface"
                + " columns (%.1f %%) at %s", loaded, chunks, at.getX(), at.getZ(), floodColumns, columns,
                columns == 0 ? 0.0 : 100.0 * floodColumns / columns, box));
        Map<String, Integer> top = new java.util.LinkedHashMap<>();
        biomes.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(8)
                .forEach(entry -> top.put(entry.getKey(), entry.getValue()));
        say(context, "valley biomes (most columns): " + top);
        say(context, String.format("valley plants: %d alder trees (%d in the floodplain); blocks %s; of those in the"
                + " floodplain %s", trees, floodTrees, blocks, inFlood));
        StreamCache cache = StreamCache.current(level);
        if (cache != null) {
            say(context, String.format("valley banks: %d decorations planned, %d pebbles, %d sedge, %d moss placed,"
                    + " %d skipped (ground not at the bank level or no air above)", cache.bankPlanned.get(),
                    cache.bankPebbles.get(), cache.bankSedge.get(), cache.bankMoss.get(), cache.bankSkipped.get()));
        }
        return floodColumns;
    }

    private static Block block(String name) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                io.github.codingjona.jonacraft.terra.fabric.JonaCraftTerra.id(name));
    }
}
