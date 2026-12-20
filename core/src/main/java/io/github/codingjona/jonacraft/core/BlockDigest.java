package io.github.codingjona.jonacraft.core;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Debug aid behind {@code /jonacraft perf digest}: one 64-bit FNV-1a hash over every block state of the already
 * loaded chunks in a box, so two worlds generated from the same seed (e.g. under different performance profiles)
 * can be compared. Never loads or generates a chunk; at most {@link #MAX_CHUNKS} chunks per call.
 */
public final class BlockDigest {
    public static final int MAX_CHUNKS = 256;

    public record Result(long hash, int chunks, int missing, long blocks) {}

    private BlockDigest() {}

    /** Server thread. Block coordinates, inclusive; refuses boxes over {@link #MAX_CHUNKS} chunks. */
    public static Result of(ServerLevel level, int x1, int z1, int x2, int z2) {
        return of(level, x1, z1, x2, z2, null);
    }

    /**
     * As {@link #of(ServerLevel, int, int, int, int)}; with {@code detail} non-null, one line per chunk is added to
     * it: chunk position, the chunk's own hash and its block counts by block id (to find what differs).
     */
    public static Result of(ServerLevel level, int x1, int z1, int x2, int z2, List<String> detail) {
        int cx1 = Math.min(x1, x2) >> 4, cx2 = Math.max(x1, x2) >> 4;
        int cz1 = Math.min(z1, z2) >> 4, cz2 = Math.max(z1, z2) >> 4;
        long area = (long) (cx2 - cx1 + 1) * (cz2 - cz1 + 1);
        if (area > MAX_CHUNKS) throw new IllegalArgumentException("At most " + MAX_CHUNKS + " chunks");
        BlockState air = Blocks.AIR.defaultBlockState();
        int airId = Block.getId(air);
        long hash = OFFSET;
        int chunks = 0, missing = 0;
        long blocks = 0;
        for (int cz = cz1; cz <= cz2; cz++) {
            for (int cx = cx1; cx <= cx2; cx++) {
                // Already loaded FULL chunks only: getChunkNow never loads or generates.
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    missing++;
                    continue;
                }
                chunks++;
                long own = OFFSET;
                // Counted per state identity; turned into names once per chunk (not once per block).
                Map<BlockState, int[]> counts = detail == null ? null : new IdentityHashMap<>();
                for (LevelChunkSection section : chunk.getSections()) {
                    blocks += SECTION_BLOCKS;
                    if (section.hasOnlyAir() && !section.getStates().maybeHas(state -> state != air)) {
                        // 4096 times plain air: the same hash steps as the loop below, in one multiplication.
                        hash = airSection(hash, airId);
                        own = airSection(own, airId);
                        if (counts != null) counts.computeIfAbsent(air, k -> new int[1])[0] += SECTION_BLOCKS;
                        continue;
                    }
                    for (int y = 0; y < 16; y++) {
                        for (int z = 0; z < 16; z++) {
                            for (int x = 0; x < 16; x++) {
                                BlockState state = section.getBlockState(x, y, z);
                                int id = Block.getId(state);
                                hash = (hash ^ id) * PRIME;
                                own = (own ^ id) * PRIME;
                                if (counts != null) counts.computeIfAbsent(state, k -> new int[1])[0]++;
                            }
                        }
                    }
                }
                if (detail != null) {
                    Map<String, Integer> named = new TreeMap<>();
                    counts.forEach((state, n) -> named.merge(state.toString(), n[0], Integer::sum));
                    detail.add(cx + " " + cz + " " + Long.toHexString(own) + " " + named);
                }
            }
        }
        return new Result(hash, chunks, missing, blocks);
    }

    private static final long OFFSET = 0xcbf29ce484222325L;
    private static final long PRIME = 0x100000001b3L;
    private static final int SECTION_BLOCKS = 4096;
    /** PRIME^4096: FNV-1a over 4096 zero bytes is a pure multiplication. */
    private static final long PRIME_4096 = pow(PRIME, SECTION_BLOCKS);

    /** FNV-1a steps for one section of a single repeated id (exact for any id, fast for id 0). */
    static long airSection(long hash, int id) {
        if (id == 0) return hash * PRIME_4096;
        for (int i = 0; i < SECTION_BLOCKS; i++) hash = (hash ^ id) * PRIME;
        return hash;
    }

    static long pow(long base, int exponent) {
        long result = 1L;
        for (int i = 0; i < exponent; i++) result *= base;
        return result;
    }
}
