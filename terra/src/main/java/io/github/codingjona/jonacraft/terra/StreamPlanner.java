package io.github.codingjona.jonacraft.terra;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Plans mountain streams: a spring high on a slope, a path that follows the steepest descent of the terrain and
 * a monotone water level along it, ending in a river, the sea or a small pond.
 *
 * <p>Pure Java so it can be tested without Minecraft. The terrain is a function of the world seed only (in the
 * game: the noise height of a column, which is known before any chunk exists), so every chunk can plan the
 * same streams on its own and write only its own columns. Nothing here depends on generation order.
 *
 * <p>Springs sit on a grid of {@link Params#cellSize()} blocks, at most one per cell. The path moves between
 * lattice points {@link #SPACING} blocks apart (the horizontal noise cell size, inside which noise heights are
 * close to bilinear) and is rasterised into 4-connected block columns, so water never has to flow diagonally.
 */
public final class StreamPlanner {
    /** Distance between path lattice points in blocks. */
    public static final int SPACING = 4;
    /** Radius of the pond that closes a stream which runs out of slope or length. */
    public static final int POND_RADIUS = 2;
    /** Lattice steps after which the stream widens from one to two columns. */
    public static final int NARROW_NODES = 8;
    private static final long SALT = 0x6A6F6E6173747265L; // "jonastre"
    private static final int[][] DIRECTIONS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}, {1, 1}, {-1, 1}, {-1, -1}, {1, -1}};

    /**
     * Surface height of a column: the y of the first non-solid block above the ground, ignoring water. Must be a
     * pure function (same result for the same column, from any thread).
     */
    @FunctionalInterface
    public interface Terrain {
        int surface(int x, int z);
    }

    /**
     * Tuning of the planner.
     *
     * @param cellSize     spring grid cell in blocks (multiple of {@link #SPACING})
     * @param springChance chance that a cell has a spring candidate
     * @param minSpringY   lowest accepted spring surface height
     * @param maxSpringY   highest accepted spring surface height
     * @param maxNodes     path length limit in lattice steps
     * @param minNodes     shorter paths are dropped
     * @param minDrop      paths that fall less than this many blocks are dropped
     * @param seaLevel     a path ends where the surface reaches {@code seaLevel + 1} (river, lake or sea level)
     */
    public record Params(int cellSize, double springChance, int minSpringY, int maxSpringY, int maxNodes,
            int minNodes, int minDrop, int seaLevel) {
        public Params {
            if (cellSize < 16 || cellSize > 1024 || cellSize % SPACING != 0) {
                throw new IllegalArgumentException("cellSize must be 16..1024 and a multiple of " + SPACING);
            }
            if (!(springChance >= 0 && springChance <= 1)) throw new IllegalArgumentException("springChance");
            if (minSpringY > maxSpringY) throw new IllegalArgumentException("minSpringY > maxSpringY");
            if (maxNodes < 2 || maxNodes > 256 || minNodes < 2 || minNodes > maxNodes) {
                throw new IllegalArgumentException("node limits");
            }
            if (minDrop < 0) throw new IllegalArgumentException("minDrop");
        }

        /** Farthest a stream column can lie from its spring on either axis. */
        public int reach() {
            return maxNodes * SPACING + POND_RADIUS + 1;
        }
    }

    /** Why a stream stopped. */
    public enum End { WATER, POND, LENGTH }

    /** One water column: block x/z and the y of its water surface block. */
    public record Column(int x, int z, int water) {}

    /**
     * A planned stream.
     *
     * @param springX     spring column
     * @param springY     water surface y at the spring
     * @param springZ     spring column
     * @param end         why the path stopped
     * @param columns     every water column, centre line first in flow order, then side and pond columns
     * @param centre      number of centre-line columns at the start of {@code columns}
     * @param minX        bounding box of all columns (inclusive)
     */
    public record Stream(int springX, int springY, int springZ, End end, List<Column> columns, int centre,
            int minX, int minZ, int maxX, int maxZ) {
        public Stream {
            columns = List.copyOf(columns);
        }

        /** Last centre-line column (where the stream ends). */
        public Column mouth() {
            return columns.get(centre - 1);
        }

        /** Whether any column lies in the given block rectangle (inclusive). */
        public boolean overlaps(int x0, int z0, int x1, int z1) {
            return minX <= x1 && maxX >= x0 && minZ <= z1 && maxZ >= z0;
        }
    }

    private StreamPlanner() {}

    /** Grid cell that contains the block coordinate. */
    public static int cell(int block, Params params) {
        return Math.floorDiv(block, params.cellSize());
    }

    /**
     * Plans the stream of one spring cell, or returns null when the cell has no spring or its path is too short
     * or too flat. Deterministic in (seed, cell, params, terrain).
     */
    public static Stream plan(long seed, int cellX, int cellZ, Params params, Terrain terrain) {
        long state = seed ^ SALT ^ cellX * 0x9E3779B97F4A7C15L ^ cellZ * 0xC2B2AE3D27D4EB4FL;
        state = mix(state);
        if (unit(state) >= params.springChance()) return null;
        int perCell = params.cellSize() / SPACING;
        state = mix(state + 1);
        int nodeX = cellX * perCell + (int) (unit(state) * perCell);
        state = mix(state + 1);
        int nodeZ = cellZ * perCell + (int) (unit(state) * perCell);
        state = mix(state + 1);
        boolean xFirst = (state & 1) == 0;

        Lattice lattice = new Lattice(terrain);
        int springSurface = lattice.height(nodeX, nodeZ);
        if (springSurface < params.minSpringY() || springSurface > params.maxSpringY()) return null;

        // Steepest descent over the lattice. A node may not touch the path again (no loops, no crossing
        // diagonals); up to two flat steps let the path cross small terraces.
        List<long[]> nodes = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        nodes.add(new long[] {nodeX, nodeZ});
        visited.add(key(nodeX, nodeZ));
        End end = End.LENGTH;
        int flat = 0;
        while (nodes.size() < params.maxNodes()) {
            long[] current = nodes.get(nodes.size() - 1);
            int cx = (int) current[0], cz = (int) current[1];
            int height = lattice.height(cx, cz);
            if (height <= params.seaLevel() + 1) {
                end = End.WATER;
                break;
            }
            int bestX = 0, bestZ = 0;
            double bestDrop = Double.NEGATIVE_INFINITY;
            for (int[] direction : DIRECTIONS) {
                int mx = cx + direction[0], mz = cz + direction[1];
                if (visited.contains(key(mx, mz)) || touchesOlder(nodes, mx, mz)) continue;
                double length = direction[0] != 0 && direction[1] != 0 ? Math.sqrt(2) : 1;
                double drop = (height - lattice.height(mx, mz)) / length;
                if (drop > bestDrop) {
                    bestDrop = drop;
                    bestX = mx;
                    bestZ = mz;
                }
            }
            if (bestDrop < 0) {
                end = End.POND;
                break;
            }
            if (bestDrop == 0) {
                if (++flat > 2) {
                    end = End.POND;
                    break;
                }
            } else {
                flat = 0;
            }
            nodes.add(new long[] {bestX, bestZ});
            visited.add(key(bestX, bestZ));
        }
        long[] last = nodes.get(nodes.size() - 1);
        if (nodes.size() < params.minNodes()
                || springSurface - lattice.height((int) last[0], (int) last[1]) < params.minDrop()) {
            return null;
        }

        // Rasterise into 4-connected columns with a monotone water level one block below the surface.
        Map<Long, Integer> water = new LinkedHashMap<>();
        List<Column> centre = new ArrayList<>();
        int x = nodeX * SPACING, z = nodeZ * SPACING;
        int level = springSurface - 1;
        centre.add(new Column(x, z, level));
        water.put(key(x, z), level);
        for (int i = 1; i < nodes.size(); i++) {
            int dx = Integer.signum((int) (nodes.get(i)[0] - nodes.get(i - 1)[0]));
            int dz = Integer.signum((int) (nodes.get(i)[1] - nodes.get(i - 1)[1]));
            boolean wide = i > NARROW_NODES;
            for (int step = 0; step < SPACING * (dx != 0 && dz != 0 ? 2 : 1); step++) {
                int sx, sz;
                if (dx != 0 && dz != 0) {
                    boolean alongX = (step % 2 == 0) == xFirst;
                    sx = alongX ? dx : 0;
                    sz = alongX ? 0 : dz;
                } else {
                    sx = dx;
                    sz = dz;
                }
                x += sx;
                z += sz;
                level = Math.min(level, lattice.surface(x, z) - 1);
                centre.add(new Column(x, z, level));
                water.merge(key(x, z), level, Math::min);
                if (wide) {
                    // Right-hand neighbour of the step direction; never above its own ground.
                    int wx = x - sz, wz = z + sx;
                    water.merge(key(wx, wz), Math.min(level, lattice.surface(wx, wz) - 1), Math::min);
                }
            }
        }
        if (end != End.WATER) {
            // A small pond where the slope runs out; only where the ground holds the water.
            for (int px = -POND_RADIUS; px <= POND_RADIUS; px++) {
                for (int pz = -POND_RADIUS; pz <= POND_RADIUS; pz++) {
                    if (px * px + pz * pz > POND_RADIUS * POND_RADIUS + 1) continue;
                    if (lattice.surface(x + px, z + pz) - 1 >= level) water.merge(key(x + px, z + pz), level, Math::min);
                }
            }
        }

        List<Column> columns = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (Column column : centre) {
            long k = key(column.x(), column.z());
            if (seen.add(k)) columns.add(new Column(column.x(), column.z(), water.get(k)));
        }
        int centreCount = columns.size();
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Map.Entry<Long, Integer> entry : water.entrySet()) {
            int cx = (int) (entry.getKey() >> 32), cz = (int) (long) entry.getKey();
            if (seen.add(entry.getKey())) columns.add(new Column(cx, cz, entry.getValue()));
        }
        for (Column column : columns) {
            minX = Math.min(minX, column.x());
            minZ = Math.min(minZ, column.z());
            maxX = Math.max(maxX, column.x());
            maxZ = Math.max(maxZ, column.z());
        }
        return new Stream(nodeX * SPACING, springSurface - 1, nodeZ * SPACING, end, columns, centreCount,
                minX, minZ, maxX, maxZ);
    }

    /** Packs a column into one long (x high, z low). */
    public static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    /** The x of a {@link #key}. */
    public static int keyX(long key) {
        return (int) (key >> 32);
    }

    /** The z of a {@link #key}. */
    public static int keyZ(long key) {
        return (int) key;
    }

    private static boolean touchesOlder(List<long[]> nodes, int x, int z) {
        for (int i = 0; i < nodes.size() - 2; i++) {
            if (Math.abs(nodes.get(i)[0] - x) <= 1 && Math.abs(nodes.get(i)[1] - z) <= 1) return true;
        }
        return false;
    }

    /** SplitMix64 finaliser: stable across JVMs, unlike relying on library random generators. */
    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static double unit(long value) {
        return (value >>> 11) * 0x1.0p-53;
    }

    /** Terrain sampled on the path lattice, with bilinear heights between lattice points. */
    private static final class Lattice {
        private final Terrain terrain;
        private final Map<Long, Integer> heights = new java.util.HashMap<>();

        Lattice(Terrain terrain) {
            this.terrain = terrain;
        }

        int height(int nodeX, int nodeZ) {
            return heights.computeIfAbsent(key(nodeX, nodeZ), k -> terrain.surface(nodeX * SPACING, nodeZ * SPACING));
        }

        int surface(int x, int z) {
            int nx = Math.floorDiv(x, SPACING), nz = Math.floorDiv(z, SPACING);
            double fx = (x - nx * SPACING) / (double) SPACING, fz = (z - nz * SPACING) / (double) SPACING;
            if (fx == 0 && fz == 0) return height(nx, nz);
            if (fz == 0) return (int) Math.floor(height(nx, nz) * (1 - fx) + height(nx + 1, nz) * fx + 0.5);
            if (fx == 0) return (int) Math.floor(height(nx, nz) * (1 - fz) + height(nx, nz + 1) * fz + 0.5);
            double top = height(nx, nz) * (1 - fx) + height(nx + 1, nz) * fx;
            double bottom = height(nx, nz + 1) * (1 - fx) + height(nx + 1, nz + 1) * fx;
            return (int) Math.floor(top * (1 - fz) + bottom * fz + 0.5);
        }
    }
}
