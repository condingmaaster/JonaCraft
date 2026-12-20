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
                .then(Commands.literal("plandigest")
                        .executes(context -> planDigest(context, 1024))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(16, TUNE_MAX_RADIUS))
                                .executes(context -> planDigest(context,
                                        IntegerArgumentType.getInteger(context, "radius")))))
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
                .then(Commands.literal("climate")
                        .then(Commands.argument("radius", IntegerArgumentType.integer(64, CLIMATE_MAX_RADIUS))
                                .then(Commands.argument("step", IntegerArgumentType.integer(4, 256))
                                        .executes(context -> climate(context,
                                                IntegerArgumentType.getInteger(context, "radius"),
                                                IntegerArgumentType.getInteger(context, "step"))))))
                .then(Commands.literal("valley")
                        .executes(context -> valley(context, 8))
                        .then(Commands.argument("chunks", IntegerArgumentType.integer(0, MAX_CHUNKS))
                                .executes(context -> valley(context,
                                        IntegerArgumentType.getInteger(context, "chunks")))))
                .then(Commands.literal("blockdump")
                        .then(Commands.argument("x1", IntegerArgumentType.integer())
                                .then(Commands.argument("z1", IntegerArgumentType.integer())
                                        .then(Commands.argument("x2", IntegerArgumentType.integer())
                                                .then(Commands.argument("z2", IntegerArgumentType.integer())
                                                        .executes(TerraDebugCommand::blockDump)))))));
    }

    /** {@code blockdump} cap: the forceload maximum, as in {@code /jonacraft perf digest}. */
    static final int DUMP_MAX_CHUNKS = 256;

    /**
     * Two-world comparison aid: writes the block state id of every block of every already loaded chunk that
     * touches a box (block coordinates, inclusive; whole chunks, full height; nothing is loaded) to
     * {@code world/jonacraft/blockdump.bin.gz}, and the name of every id that occurs to
     * {@code blockdump-palette.txt}. Format, big-endian: magic {@code JCBD}, version 1, lowest section y, section
     * count, chunk count; then per chunk its x, z and section count x 4096 ids in y, z, x order. Size: 4 bytes per
     * block, about 100 MB uncompressed for 256 chunks (about 2 MB gzipped). It runs on the server thread and stalls
     * it for several seconds; debug use only. {@code candidate/perf/blockdiff.py} compares two dumps position by
     * position by state name, because the numeric ids may differ between two server starts.
     */
    private static int blockDump(CommandContext<CommandSourceStack> context) {
        ServerLevel level = context.getSource().getLevel();
        int x1 = IntegerArgumentType.getInteger(context, "x1"), z1 = IntegerArgumentType.getInteger(context, "z1");
        int x2 = IntegerArgumentType.getInteger(context, "x2"), z2 = IntegerArgumentType.getInteger(context, "z2");
        int cx1 = Math.min(x1, x2) >> 4, cx2 = Math.max(x1, x2) >> 4;
        int cz1 = Math.min(z1, z2) >> 4, cz2 = Math.max(z1, z2) >> 4;
        if ((long) (cx2 - cx1 + 1) * (cz2 - cz1 + 1) > DUMP_MAX_CHUNKS) {
            context.getSource().sendFailure(Component.literal("blockdump: at most " + DUMP_MAX_CHUNKS + " chunks"));
            return 0;
        }
        List<LevelChunk> chunks = new java.util.ArrayList<>();
        for (int cz = cz1; cz <= cz2; cz++) {
            for (int cx = cx1; cx <= cx2; cx++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk != null) chunks.add(chunk);
            }
        }
        int sections = level.getSectionsCount();
        java.nio.file.Path dir = context.getSource().getServer()
                .getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("jonacraft");
        java.util.BitSet seen = new java.util.BitSet();
        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(4096 * 4);
        try {
            java.nio.file.Files.createDirectories(dir);
            try (var out = new java.io.DataOutputStream(new java.util.zip.GZIPOutputStream(
                    new java.io.BufferedOutputStream(java.nio.file.Files.newOutputStream(dir.resolve("blockdump.bin.gz"))),
                    1 << 16))) {
                out.writeInt(0x4A434244);
                out.writeInt(1);
                out.writeInt(level.getMinSection());
                out.writeInt(sections);
                out.writeInt(chunks.size());
                for (LevelChunk chunk : chunks) {
                    out.writeInt(chunk.getPos().x);
                    out.writeInt(chunk.getPos().z);
                    LevelChunkSection[] array = chunk.getSections();
                    for (int s = 0; s < sections; s++) {
                        LevelChunkSection section = array[s];
                        buffer.clear();
                        for (int i = 0; i < 4096; i++) {
                            int id = Block.getId(section.getBlockState(i & 15, i >> 8, i >> 4 & 15));
                            seen.set(id);
                            buffer.putInt(id);
                        }
                        out.write(buffer.array(), 0, buffer.position());
                    }
                }
            }
            StringBuilder palette = new StringBuilder();
            for (int id = seen.nextSetBit(0); id >= 0; id = seen.nextSetBit(id + 1)) {
                palette.append(id).append(' ').append(Block.stateById(id)).append('\n');
            }
            java.nio.file.Files.writeString(dir.resolve("blockdump-palette.txt"), palette);
        } catch (java.io.IOException e) {
            context.getSource().sendFailure(Component.literal("blockdump failed: " + e));
            return 0;
        }
        String line = String.format("blockdump: %d chunks, %d states, %s", chunks.size(), seen.cardinality(), dir);
        io.github.codingjona.jonacraft.terra.fabric.JonaCraftTerra.LOGGER.info(line);
        say(context, line);
        return chunks.size();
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

    /**
     * Proof of unchanged plans: one 64-bit digest over every stream that has a column in the square of
     * {@code radius} blocks around the caller (spring, end, counts and every column in planning order, in the
     * fixed cell order of {@link StreamCache#streamsIn}). Two builds that plan the same streams print the same
     * digest. Cells not cached yet are planned, within a 20 s budget (said if it ran out).
     */
    private static int planDigest(CommandContext<CommandSourceStack> context, int radius) {
        StreamCache cache = cache(context);
        if (cache == null) return 0;
        BlockPos at = BlockPos.containing(context.getSource().getPosition());
        long start = System.nanoTime();
        StreamCache.Found found = cache.streamsIn(at.getX() - radius, at.getZ() - radius,
                at.getX() + radius, at.getZ() + radius, start + TUNE_BUDGET_NANOS);
        long digest = 0x9E3779B97F4A7C15L;
        long columns = 0;
        for (StreamPlanner.Stream stream : found.streams()) {
            digest = mixDigest(digest, stream.springX(), stream.springY(), stream.springZ(), stream.end().ordinal(),
                    stream.centre(), stream.tarns(), stream.notches());
            // The centre line is in flow order; the side, tarn and pond columns after it are a set (their order
            // may differ between two server starts), so they are mixed with a sum.
            long others = 0;
            for (int i = 0; i < stream.columns().size(); i++) {
                StreamPlanner.Column column = stream.columns().get(i);
                if (i < stream.centre()) {
                    digest = mixDigest(digest, column.x(), column.z(), column.water(), column.floor(), 0, 0, 0);
                } else {
                    others += mixDigest(0x1234567L, column.x(), column.z(), column.water(), column.floor(), 0, 0, 0);
                }
                columns++;
            }
            digest = mixDigest(digest, others, 0, 0, 0, 0, 0, 0);
        }
        String line = String.format("plandigest: %016x over %d streams, %d columns (radius %d around %d %d)%s;"
                        + " %.1f s", digest, found.streams().size(), columns, radius, at.getX(), at.getZ(),
                found.complete() ? "" : " INCOMPLETE (planning budget used up)", (System.nanoTime() - start) / 1e9);
        io.github.codingjona.jonacraft.terra.fabric.JonaCraftTerra.LOGGER.info(line);
        say(context, line);
        return found.streams().size();
    }

    private static long mixDigest(long state, long a, long b, long c, long d, long e, long f, long g) {
        long[] values = {a, b, c, d, e, f, g};
        for (long value : values) {
            state = (state ^ value) * 0x9E3779B97F4A7C15L;
            state ^= state >>> 29;
            state *= 0xBF58476D1CE4E5B9L;
            state ^= state >>> 32;
        }
        return state;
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
                        + " %.3f ms per chunk (planning included); %d cells found being planned by another thread", plans,
                plans == 0 ? 0.0 : cache.planNanos.get() / 1e6 / plans, chunks,
                chunks == 0 ? 0.0 : cache.chunkNanos.get() / 1e6 / chunks, cache.sharedCells()));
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

    /** {@code climate} caps: grid radius and step, at most this many points, and a 20 s budget. */
    static final int CLIMATE_MAX_RADIUS = 2048;
    static final int CLIMATE_MAX_POINTS = 70_000;

    /**
     * Climate survey without loading a chunk: on a grid of {@code step} blocks within {@code radius} of the caller,
     * the terrain height of the stream sampler (the router's own height, see {@link StreamCache}), the six climate
     * values at that height and the biome the biome source picks there go to the server log, one line per point
     * ({@code climate x z height t h c e d w biome}, climate values x 10000). Then every planned stream whose
     * spring lies in the area: where it ends and whether floodplain lies within 24 blocks of its mouth (4-block
     * grid, surface biome at the sampled height), as a log line per stream and as a summary.
     */
    private static int climate(CommandContext<CommandSourceStack> context, int radius, int step) {
        StreamCache cache = cache(context);
        if (cache == null) return 0;
        int side = 2 * (radius / step) + 1;
        if ((long) side * side > CLIMATE_MAX_POINTS) {
            context.getSource().sendFailure(Component.literal("climate: more than " + CLIMATE_MAX_POINTS
                    + " points; use a larger step"));
            return 0;
        }
        ServerLevel level = context.getSource().getLevel();
        var source = level.getChunkSource().getGenerator().getBiomeSource();
        var sampler = level.getChunkSource().randomState().sampler();
        BlockPos at = BlockPos.containing(context.getSource().getPosition());
        long deadline = System.nanoTime() + TUNE_BUDGET_NANOS;
        String flood = io.github.codingjona.jonacraft.terra.TerraIds.id(io.github.codingjona.jonacraft.terra.TerraIds.FLOODPLAIN);
        int points = 0, floods = 0;
        boolean complete = true;
        for (int i = -(radius / step); i <= radius / step && complete; i++) {
            for (int j = -(radius / step); j <= radius / step; j++) {
                if (System.nanoTime() > deadline) {
                    complete = false;
                    break;
                }
                int x = at.getX() + i * step, z = at.getZ() + j * step;
                int height = cache.terrainHeight(x, z);
                var point = sampler.sample(x >> 2, height >> 2, z >> 2);
                String biome = source.getNoiseBiome(x >> 2, height >> 2, z >> 2, sampler).unwrapKey()
                        .map(key -> key.location().toString()).orElse("?");
                if (biome.equals(flood)) floods++;
                points++;
                io.github.codingjona.jonacraft.terra.fabric.JonaCraftTerra.LOGGER.info(
                        "climate {} {} {} {} {} {} {} {} {} {}", x, z, height, point.temperature(), point.humidity(),
                        point.continentalness(), point.erosion(), point.depth(), point.weirdness(), biome);
            }
        }
        say(context, String.format("climate: %d grid points (step %d, radius %d) logged, %d floodplain (%.1f %%)%s",
                points, step, radius, floods, points == 0 ? 0.0 : 100.0 * floods / points,
                complete ? "" : "; time budget used up, grid incomplete"));
        if (!complete) return points;
        StreamCache.Found found = cache.streamsIn(at.getX() - radius, at.getZ() - radius, at.getX() + radius,
                at.getZ() + radius, deadline);
        Map<String, int[]> ends = new TreeMap<>();
        boolean checked = true;
        for (StreamPlanner.Stream stream : found.streams()) {
            if (System.nanoTime() > deadline) {
                checked = false;
                break;
            }
            if (Math.abs(stream.springX() - at.getX()) > radius || Math.abs(stream.springZ() - at.getZ()) > radius) continue;
            StreamPlanner.Column mouth = stream.mouth();
            int nearest = -1;
            for (int dx = -24; dx <= 24; dx += 4) {
                for (int dz = -24; dz <= 24; dz += 4) {
                    int d = Math.max(Math.abs(dx), Math.abs(dz));
                    if (nearest >= 0 && d >= nearest) continue;
                    int x = mouth.x() + dx, z = mouth.z() + dz;
                    int height = cache.terrainHeight(x, z);
                    boolean isFlood = source.getNoiseBiome(x >> 2, height >> 2, z >> 2, sampler).unwrapKey()
                            .map(key -> key.location().toString().equals(flood)).orElse(false);
                    if (isFlood) nearest = d;
                }
            }
            // The course: every 8th centre column, floodplain at the column or 8 blocks to a side.
            boolean crosses = false;
            List<StreamPlanner.Column> columns = stream.columns().subList(0, stream.centre());
            for (int c = columns.size() - 1; c >= 0 && !crosses; c -= 8) {
                StreamPlanner.Column column = columns.get(c);
                for (int[] offset : new int[][] {{0, 0}, {8, 0}, {-8, 0}, {0, 8}, {0, -8}}) {
                    int x = column.x() + offset[0], z = column.z() + offset[1];
                    int height = cache.terrainHeight(x, z);
                    if (source.getNoiseBiome(x >> 2, height >> 2, z >> 2, sampler).unwrapKey()
                            .map(key -> key.location().toString().equals(flood)).orElse(false)) {
                        crosses = true;
                        break;
                    }
                }
            }
            int[] counts = ends.computeIfAbsent(stream.end().name(), key -> new int[3]);
            counts[0]++;
            if (nearest >= 0) counts[1]++;
            if (crosses) counts[2]++;
            io.github.codingjona.jonacraft.terra.fabric.JonaCraftTerra.LOGGER.info("climate mouth {} {} {} {} {} {}",
                    mouth.x(), mouth.z(), mouth.water(), stream.end(), nearest, crosses);
        }
        StringBuilder line = new StringBuilder();
        int[] all = new int[3];
        ends.forEach((end, counts) -> {
            line.append(String.format(" %s %d/%d of %d;", end, counts[1], counts[2], counts[0]));
            for (int i = 0; i < 3; i++) all[i] += counts[i];
        });
        say(context, String.format("climate streams: mouth with floodplain within 24 blocks / course through or within"
                + " 8 blocks of floodplain:%s all %d/%d of %d%s", line, all[1], all[2], all[0],
                found.complete() && checked ? "" : " (time budget used up, incomplete)"));
        return points;
    }

    /**
     * Floodplain and stream bank survey in the loaded chunks within {@code chunks} chunks of the caller (nothing
     * is loaded; the survey stops after the 5 s budget and says so): surface biome per 4x4 column (the biome stored in the chunk at the surface height), alder trees
     * (connected groups of alder logs; a tree cut by an unloaded chunk border counts in part) inside and outside the floodplain, the valley plants, river pebbles and moss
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
        Map<Long, Boolean> logs = new java.util.HashMap<>();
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
                            logs.put(BlockPos.asLong(x * 16 + lx, baseY + ly, z * 16 + lz), inside);
                        }
                    }
                }
            }
        }
        // Trees: groups of alder logs touching in any of the 26 directions (stems, branches and clump stems of one
        // tree touch; two trees touching count once). In the floodplain when the lowest log of the group is.
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (long start : logs.keySet()) {
            if (!seen.add(start)) continue;
            trees++;
            long lowest = start;
            java.util.ArrayDeque<Long> queue = new java.util.ArrayDeque<>(List.of(start));
            while (!queue.isEmpty()) {
                long log = queue.poll();
                if (BlockPos.getY(log) < BlockPos.getY(lowest)) lowest = log;
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            long next = BlockPos.offset(log, dx, dy, dz);
                            if (logs.containsKey(next) && seen.add(next)) queue.add(next);
                        }
                    }
                }
            }
            if (logs.get(lowest)) floodTrees++;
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
        say(context, String.format("valley plants: %d alder trees (connected log groups; %d in the floodplain); blocks %s; of those in the"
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
