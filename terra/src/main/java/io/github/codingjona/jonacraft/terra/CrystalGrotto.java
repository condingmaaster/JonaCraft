package io.github.codingjona.jonacraft.terra;

import java.util.ArrayList;
import java.util.List;

/**
 * The citrine grotto rule, pure (no Minecraft types): from an origin, which cells get a cluster, of which size and
 * on which face.
 *
 * <p><b>Determinism rule.</b> Every cell the rule reads or writes lies in the chunk of the origin
 * ({@link #inChunk}); a cell outside it is neither read nor written, as if it were not there. The world side runs
 * the rule right after the carvers of that chunk, before any decoration of it or of a neighbour. At that point the
 * chunk holds only noise, surface and carvers, which every run generates identically, and nothing else writes into
 * it, so a seed always gives the same clusters, whatever order the worker threads decorate chunks in. Reading a
 * neighbour (even one that has its terrain) would bring back that order: vanilla features of the neighbours write
 * ores, sculk and blobs across chunk borders whenever they happen to run.
 *
 * <p>Random numbers are drawn up front, the same count for every attempt, so a read never shifts a later roll.
 */
public final class CrystalGrotto {
    /** What the rule may ask about a cell; only ever asked for cells inside the origin's chunk. */
    public interface Cells {
        /** True if the cell is air a cluster may take. */
        boolean air(int x, int y, int z);

        /**
         * True if the cell is base stone whose face towards the neighbour in direction {@code face} (index into
         * {@link #FACE_STEPS}, pointing from the support to the cluster) can hold a cluster.
         */
        boolean support(int x, int y, int z, int face);
    }

    /** Random draws; the world side passes its feature random. */
    public interface Draws {
        int nextInt(int bound);

        double nextDouble();
    }

    /** A cluster: cell, size (0 small, 1 medium, 2 large) and the face index it points to (away from its support). */
    public record Cluster(int x, int y, int z, int size, int facing) {}

    /** The six face steps in {@code Direction.values()} order: down, up, north, south, west, east. */
    public static final int[][] FACE_STEPS = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    private CrystalGrotto() {}

    /** True if block (x, z) lies in the chunk of block (originX, originZ). */
    public static boolean inChunk(int originX, int originZ, int x, int z) {
        return (x >> 4) == (originX >> 4) && (z >> 4) == (originZ >> 4);
    }

    /**
     * The clusters of one grotto. The origin must be air (asked here); then {@code tries} cells within
     * {@code radius} are tried, each on the support faces in a random order. Large clusters grow near the centre,
     * small ones at the edge.
     */
    public static List<Cluster> plan(int ox, int oy, int oz, int radius, int tries, Draws draws, Cells cells) {
        int[] offsets = new int[tries * 3];
        int[][] order = new int[tries][FACE_STEPS.length];
        double[] rolls = new double[tries];
        for (int attempt = 0; attempt < tries; attempt++) {
            for (int axis = 0; axis < 3; axis++) offsets[attempt * 3 + axis] = draws.nextInt(2 * radius + 1) - radius;
            int[] faces = order[attempt];
            for (int i = 0; i < faces.length; i++) faces[i] = i;
            // Random face order, so floors, walls and ceilings are equally likely where all exist.
            for (int i = faces.length - 1; i > 0; i--) {
                int j = draws.nextInt(i + 1);
                int swap = faces[i];
                faces[i] = faces[j];
                faces[j] = swap;
            }
            rolls[attempt] = draws.nextDouble();
        }
        List<Cluster> out = new ArrayList<>();
        if (!cells.air(ox, oy, oz)) return out;
        java.util.Set<Long> taken = new java.util.HashSet<>();
        for (int attempt = 0; attempt < tries; attempt++) {
            int dx = offsets[attempt * 3], dy = offsets[attempt * 3 + 1], dz = offsets[attempt * 3 + 2];
            double distance = (dx * dx + dy * dy + dz * dz) / (double) (radius * radius);
            if (distance > 1) continue;
            int x = ox + dx, y = oy + dy, z = oz + dz;
            if (!inChunk(ox, oz, x, z)) continue;
            long key = ((x & 0x3FFFFFFL) << 38) | ((z & 0x3FFFFFFL) << 12) | (y & 0xFFFL);
            // A cell taken by an earlier attempt is no longer air.
            if (taken.contains(key) || !cells.air(x, y, z)) continue;
            double roll = rolls[attempt];
            int size = roll < 0.55 * (1 - distance) ? 2 : roll < 0.85 - 0.3 * distance ? 1 : 0;
            for (int face : order[attempt]) {
                int[] step = FACE_STEPS[face];
                int sx = x + step[0], sy = y + step[1], sz = z + step[2];
                if (!inChunk(ox, oz, sx, sz)) continue;
                // The support lies towards `face`; the cluster points the other way.
                int facing = face ^ 1;
                if (!cells.support(sx, sy, sz, facing)) continue;
                out.add(new Cluster(x, y, z, size, facing));
                taken.add(key);
                break;
            }
        }
        return out;
    }
}
