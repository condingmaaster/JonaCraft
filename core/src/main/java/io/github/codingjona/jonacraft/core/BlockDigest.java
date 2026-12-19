package io.github.codingjona.jonacraft.core;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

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
        long hash = 0xcbf29ce484222325L;
        int chunks = 0, missing = 0;
        long blocks = 0;
        for (int cz = cz1; cz <= cz2; cz++) {
            for (int cx = cx1; cx <= cx2; cx++) {
                // FULL chunks only, and only if already loaded: no generation, no load.
                if (!(level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false) instanceof LevelChunk chunk)) {
                    missing++;
                    continue;
                }
                chunks++;
                long own = 0xcbf29ce484222325L;
                Map<String, Integer> counts = detail == null ? null : new TreeMap<>();
                for (LevelChunkSection section : chunk.getSections()) {
                    for (int y = 0; y < 16; y++) {
                        for (int z = 0; z < 16; z++) {
                            for (int x = 0; x < 16; x++) {
                                BlockState state = section.getBlockState(x, y, z);
                                int id = Block.getId(state);
                                hash = (hash ^ id) * 0x100000001b3L;
                                own = (own ^ id) * 0x100000001b3L;
                                if (counts != null) counts.merge(state.toString(), 1, Integer::sum);
                                blocks++;
                            }
                        }
                    }
                }
                if (detail != null) detail.add(cx + " " + cz + " " + Long.toHexString(own) + " " + counts);
            }
        }
        return new Result(hash, chunks, missing, blocks);
    }
}
