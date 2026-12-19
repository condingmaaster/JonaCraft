package io.github.codingjona.jonacraft.terra;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Plans mountain streams: a spring high on a slope, a path that follows the steepest descent of the terrain and
 * a monotone water level along it, ending where the ground reaches sea level (a river, lake or the sea), or in a
 * small pond when no way down is found within the bounds.
 *
 * <p>Pure Java so it can be tested without Minecraft. The terrain is a function of the world seed only (in the
 * game: the noise height of a column, which is known before any chunk exists), so every chunk can plan the
 * same streams on its own and write only its own columns. Nothing here depends on generation order.
 *
 * <p>Springs sit on a grid of {@link Params#cellSize()} blocks, at most one per cell. The path moves between
 * lattice points {@link #SPACING} blocks apart (the horizontal noise cell size, inside which noise heights are
 * close to bilinear) and is rasterised into 4-connected block columns, so water never has to flow diagonally.
 *
 * <p>Closed basins (a lattice point with no lower unvisited neighbour) are left by fill and spill: a bounded
 * priority flood from the pit finds the lowest outlet (the smallest "highest point on the way" to any lattice
 * point lower than the pit, over at most {@link #MAX_FLOOD} points within {@link #FLOOD_RADIUS} of the pit). If
 * the outlet lies at most {@link #MAX_RISE} above the pit, the stream continues from there: a rise of up to
 * {@link #NOTCH} blocks is cut as a notch (the channel keeps its level through the rim), a higher rise fills a
 * tarn up to {@link #NOTCH} below the rim and the outlet notch drains it. The flood depends only on the pit and
 * the terrain, so two streams entering the same basin plan the same tarn.
 *
 * <p>Before a pit is flooded, the terrain is asked whether water already stands there ({@link Terrain#water}: in
 * the game the noise aquifer's lakes above sea level). If so the stream ends at that lake: its mouth is the first
 * column whose ground lies at or below the lake surface, with the water at the surface. The writer banks every
 * dry cell beside a mouth and leaves fluid cells alone, so a lake that is really there takes the stream in, and
 * a lake that is missing (a wrong answer) leaves a pond held by its banks.
 */
public final class StreamPlanner {
    /** Distance between path lattice points in blocks. */
    public static final int SPACING = 4;
    /** Radius of the pond that closes a stream which runs out of slope or length. */
    public static final int POND_RADIUS = 2;
    /** Lattice steps after which the stream widens from one to two columns. */
    public static final int NARROW_NODES = 8;
    /** Lattice steps after which the stream widens from two to three columns. */
    public static final int WIDE_NODES = 32;
    /** Highest rim above a pit (blocks) that a stream can still leave the basin over. */
    public static final int MAX_RISE = 20;
    /** Rim heights up to this many blocks above the water are cut through instead of filled. */
    public static final int NOTCH = 2;
    /** Lattice points a basin flood may visit, and the farthest it may go from its pit (lattice steps). */
    public static final int MAX_FLOOD = 1024;
    public static final int FLOOD_RADIUS = 32;
    /** Basin escapes (notches, tarns, flats) per stream. */
    public static final int MAX_ESCAPES = 16;
    /**
     * All floods of one plan together visit at most this many times {@code maxFlood} points (bounds the work
     * and the tarn columns of one plan; a flood that would exceed the rest ends the stream in a pond).
     */
    public static final int FLOOD_TOTAL_FACTOR = 4;
    /** Lake ends: columns within this many blocks of the mouth (Chebyshev) that lie below the lake are raised to it. */
    public static final int LAKE_RAISE_RADIUS = 8;

    /**
     * Basin bounds of a plan. {@link #BOUNDS} holds the values above, which the game uses; other values are for
     * tuning experiments ({@code /jonacraft_terra streamtune}), which never write a block.
     */
    public record Bounds(int maxRise, int maxFlood, int floodRadius, int maxEscapes) {}

    public static final Bounds BOUNDS = new Bounds(MAX_RISE, MAX_FLOOD, FLOOD_RADIUS, MAX_ESCAPES);
    private static final long SALT = 0x6A6F6E6173747265L; // "jonastre"
    private static final int[][] DIRECTIONS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}, {1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
    private static final int[][] SIDES = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    /**
     * Surface height of a column: the y of the first non-solid block above the ground, ignoring water. Must be a
     * pure function (same result for the same column, from any thread).
     */
    @FunctionalInterface
    public interface Terrain {
        int surface(int x, int z);

        /**
         * The y of the highest block of surface water standing on the ground of the column (a lake or pool
         * above sea level), or {@link #NO_WATER} where the first block above the ground is not water. Asked only
         * at pits of a path (at most {@link #MAX_ESCAPES} + 1 times per plan). Must be pure like
         * {@link #surface}; it may be wrong: a stream that ends at a lake that is not there ends in a pond held
         * by its banks.
         */
        default int water(int x, int z) {
            return NO_WATER;
        }
    }

    /** {@link Terrain#water} where there is no surface water. */
    public static final int NO_WATER = Integer.MIN_VALUE;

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
     * @param seaLevel     a path ends where the ground reaches {@code seaLevel} (river, lake or sea level)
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

        /**
         * Farthest a stream column can lie from its spring on either axis: the path, a basin flood around its
         * last pit, the bilinear cell around a tarn point and a side or pond column.
         */
        public int reach() {
            return (maxNodes + FLOOD_RADIUS + 2) * SPACING;
        }
    }

    /**
     * Why a stream stopped: ground at sea level, a lake above sea level (its mouth joins the lake surface), no
     * way down within the bounds, or the length limit.
     */
    public enum End { WATER, LAKE, POND, LENGTH }

    /**
     * One water column: block x/z, the y of its top source ({@code water}) and of its lowest source
     * ({@code floor}). A channel column has one source ({@code floor == water}); a tarn column and a column at
     * a river mouth reach down to the ground.
     */
    public record Column(int x, int z, int water, int floor) {
        public Column {
            if (floor > water) throw new IllegalArgumentException("floor above water");
        }

        public Column(int x, int z, int water) {
            this(x, z, water, water);
        }
    }

    /**
     * A planned stream.
     *
     * @param springX     spring column
     * @param springY     water surface y at the spring
     * @param springZ     spring column
     * @param end         why the path stopped
     * @param columns     every water column, centre line first in flow order, then side, tarn and pond columns
     * @param centre      number of centre-line columns at the start of {@code columns}
     * @param tarns       tarns filled on the way (basins left over a filled rim)
     * @param notches     basins and flats left without filling (rim cut through or level ground crossed)
     * @param minX        bounding box of all columns (inclusive)
     */
    public record Stream(int springX, int springY, int springZ, End end, List<Column> columns, int centre,
            int tarns, int notches, int minX, int minZ, int maxX, int maxZ) {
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

    /** A filled basin: its lattice points (reachable from the pit below the rim) and the water level. */
    private record Tarn(Set<Long> nodes, int water, int rim) {}

    /** Result of a basin flood: the outlet point, every point the flood took, and the tarn if one is filled. */
    private record Escape(long outlet, Set<Long> taken, Tarn tarn) {}

    /**
     * Plans the stream of one spring cell, or returns null when the cell has no spring or its path is too short
     * or too flat. Deterministic in (seed, cell, params, terrain).
     */
    public static Stream plan(long seed, int cellX, int cellZ, Params params, Terrain terrain) {
        return plan(seed, cellX, cellZ, params, terrain, BOUNDS);
    }

    /** Like {@link #plan(long, int, int, Params, Terrain)} with other basin bounds (tuning experiments). */
    public static Stream plan(long seed, int cellX, int cellZ, Params params, Terrain terrain, Bounds bounds) {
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
        // diagonals). Where no neighbour is lower (a pit or a flat), a bounded flood looks for the way out.
        List<long[]> nodes = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        List<Tarn> tarns = new ArrayList<>();
        nodes.add(new long[] {nodeX, nodeZ});
        visited.add(key(nodeX, nodeZ));
        End end = End.LENGTH;
        int escapes = 0, notches = 0, lake = NO_WATER, flooded = 0;
        while (nodes.size() < params.maxNodes()) {
            long[] current = nodes.get(nodes.size() - 1);
            int cx = (int) current[0], cz = (int) current[1];
            int height = lattice.height(cx, cz);
            if (height <= params.seaLevel() + 1) {
                end = End.WATER;
                break;
            }
            int bestX = 0, bestZ = 0;
            double bestDrop = 0;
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
            if (bestDrop > 0) {
                nodes.add(new long[] {bestX, bestZ});
                visited.add(key(bestX, bestZ));
                continue;
            }
            // A pit under standing water above sea level: the stream ends where it reaches the lake surface.
            int surfaceWater = terrain.water(cx * SPACING, cz * SPACING);
            if (surfaceWater != NO_WATER && surfaceWater > params.seaLevel() && surfaceWater >= height) {
                lake = surfaceWater;
                end = End.LAKE;
                break;
            }
            int floodLimit = Math.min(bounds.maxFlood(), FLOOD_TOTAL_FACTOR * bounds.maxFlood() - flooded);
            Escape escape = escapes < bounds.maxEscapes() && floodLimit > 0 ? escape(lattice, cx, cz, bounds, floodLimit) : null;
            if (escape == null) {
                end = End.POND;
                break;
            }
            escapes++;
            flooded += escape.taken().size();
            // Cut the path back to its first point inside the flooded area and leave through the flood (only
            // over points it took, 4-connected, so the channel never crosses ground the flood did not price).
            int first = 0;
            while (!escape.taken().contains(key((int) nodes.get(first)[0], (int) nodes.get(first)[1]))) first++;
            List<long[]> way = way(nodes.get(first), escape.outlet(), escape.taken());
            nodes.subList(first + 1, nodes.size()).clear();
            for (int i = 1; i < way.size(); i++) nodes.add(way.get(i));
            visited.clear();
            for (long[] node : nodes) visited.add(key((int) node[0], (int) node[1]));
            visited.addAll(escape.taken());
            if (escape.tarn() != null) {
                // A higher tarn over an earlier one submerges it (an earlier tarn in the flood is always lower
                // or level, see the class comment); a level one stays as it is.
                Tarn tarn = escape.tarn();
                tarns.removeIf(old -> old.water() < tarn.water() && !Collections.disjoint(old.nodes(), escape.taken()));
                tarns.add(tarn);
            } else {
                notches++;
            }
        }
        if (nodes.size() > params.maxNodes()) nodes.subList(params.maxNodes(), nodes.size()).clear();

        // Tarn columns: every column of a bilinear cell whose corners all lie in the tarn or at or above its
        // rim (so no corner leads out of the basin), wherever the ground is at or below the tarn level.
        Map<Long, Integer> tarnWater = new HashMap<>();
        for (Tarn tarn : tarns) {
            Set<Long> cells = new HashSet<>();
            for (long node : tarn.nodes()) {
                int nx = keyX(node), nz = keyZ(node);
                for (int ox = -1; ox <= 0; ox++) {
                    for (int oz = -1; oz <= 0; oz++) {
                        int qx = nx + ox, qz = nz + oz;
                        if (!cells.add(key(qx, qz))) continue;
                        boolean inside = true;
                        for (int corner = 0; corner < 4 && inside; corner++) {
                            int kx = qx + (corner & 1), kz = qz + (corner >> 1);
                            inside = tarn.nodes().contains(key(kx, kz)) || lattice.height(kx, kz) >= tarn.rim();
                        }
                        if (!inside) continue;
                        for (int x = qx * SPACING; x < (qx + 1) * SPACING; x++) {
                            for (int z = qz * SPACING; z < (qz + 1) * SPACING; z++) {
                                if (lattice.surface(x, z) - 1 <= tarn.water()) tarnWater.merge(key(x, z), tarn.water(), Math::max);
                            }
                        }
                    }
                }
            }
        }

        // Rasterise into 4-connected columns with a monotone water level: one block below the surface in a
        // channel, the tarn level in a tarn, never below sea level (the last column joins the water there).
        int sea = params.seaLevel();
        Map<Long, int[]> water = new LinkedHashMap<>();
        tarnWater.forEach((k, level) -> water.put(k, new int[] {level, Math.min(level, lattice.surface(keyX(k), keyZ(k)) - 1)}));
        List<long[]> centre = new ArrayList<>();
        int x = nodeX * SPACING, z = nodeZ * SPACING;
        // A spring inside a tarn of its own stream (it rose in the basin) starts at the tarn level.
        int level = Math.max(springSurface - 1, tarnWater.getOrDefault(key(x, z), Integer.MIN_VALUE));
        centre.add(new long[] {x, z, level});
        put(water, x, z, level, Math.min(level, springSurface - 1));
        boolean mouth = false;
        End reached = null;
        rasterise:
        for (int i = 1; i < nodes.size(); i++) {
            int dx = Integer.signum((int) (nodes.get(i)[0] - nodes.get(i - 1)[0]));
            int dz = Integer.signum((int) (nodes.get(i)[1] - nodes.get(i - 1)[1]));
            int width = i > WIDE_NODES ? 3 : i > NARROW_NODES ? 2 : 1;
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
                int ground = lattice.surface(x, z) - 1;
                int above = Math.min(level, tarnWater.getOrDefault(key(x, z), Integer.MAX_VALUE));
                level = Math.min(level, tarnWater.getOrDefault(key(x, z), ground));
                if (ground <= sea) {
                    level = sea;
                    mouth = true;
                    reached = End.WATER;
                } else if (lake != NO_WATER && ground <= lake && above >= lake) {
                    // The lake shore: the first column whose ground lies at or below the lake surface, joined at
                    // that surface, reached by water that is not below it yet. (A column of a lower tarn on the
                    // way, with water below the lake surface, is no shore; if no shore follows, the stream ends
                    // in a pond.)
                    level = lake;
                    mouth = true;
                    reached = End.LAKE;
                }
                centre.add(new long[] {x, z, level});
                put(water, x, z, level, Math.min(level, ground));
                // Side columns (right-hand, then left-hand neighbour of the step); never above their own ground
                // or tarn, never below sea level.
                for (int side = 1; side < width; side++) {
                    int wx = side == 1 ? x - sz : x + sz, wz = side == 1 ? z + sx : z - sx;
                    int sideGround = lattice.surface(wx, wz) - 1;
                    int top = Math.max(Math.min(level, tarnWater.getOrDefault(key(wx, wz), sideGround)), sea);
                    put(water, wx, wz, top, Math.min(top, sideGround));
                }
                if (mouth) break rasterise;
            }
        }
        if (mouth) {
            end = reached;
        } else if (end == End.WATER || end == End.LAKE) {
            // The last lattice point is at sea level + 1 (or under the lake) but no column reached the water's
            // ground: end as a pond rather than at a step above the water.
            end = End.POND;
        }
        if (end == End.LAKE) {
            // Columns beside the mouth (or on a diagonal shore) whose ground lies below the lake surface stand in
            // the lake: they hold water up to the surface like the lake around them, so no step of falling water
            // is written into the lake (where vanilla would turn it into sources) and, if the lake is missing,
            // their banks hold that water like the mouth's. Only near the mouth, and never tarn water (a tarn
            // keeps its own level).
            for (Map.Entry<Long, int[]> entry : water.entrySet()) {
                int[] w = entry.getValue();
                long k = entry.getKey();
                if (Math.abs(keyX(k) - x) > LAKE_RAISE_RADIUS || Math.abs(keyZ(k) - z) > LAKE_RAISE_RADIUS
                        || tarnWater.containsKey(k)) {
                    continue;
                }
                if (w[0] < lake) {
                    w[1] = Math.min(w[1], lake);
                    w[0] = lake;
                }
            }
        }
        if (end != End.WATER && end != End.LAKE) {
            // A small pond where the slope runs out; only where the ground holds the water.
            for (int px = -POND_RADIUS; px <= POND_RADIUS; px++) {
                for (int pz = -POND_RADIUS; pz <= POND_RADIUS; pz++) {
                    if (px * px + pz * pz > POND_RADIUS * POND_RADIUS + 1) continue;
                    if (lattice.surface(x + px, z + pz) - 1 >= level) put(water, x + px, z + pz, level, level);
                }
            }
        }
        long[] last = centre.get(centre.size() - 1);
        if (nodes.size() < params.minNodes() || centre.get(0)[2] - last[2] < params.minDrop() - 1) return null;

        // The centre line in flow order, each column once (a later visit of a column already on the line, only
        // possible inside a tarn, cuts the loop back to the first visit so the line stays 4-connected).
        List<long[]> line = new ArrayList<>();
        Map<Long, Integer> index = new HashMap<>();
        for (long[] column : centre) {
            long k = key((int) column[0], (int) column[1]);
            Integer seen = index.get(k);
            if (seen != null) {
                for (int i = seen + 1; i < line.size(); i++) index.remove(key((int) line.get(i)[0], (int) line.get(i)[1]));
                line.subList(seen + 1, line.size()).clear();
                continue;
            }
            index.put(k, line.size());
            line.add(column);
        }
        List<Column> columns = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (long[] column : line) {
            long k = key((int) column[0], (int) column[1]);
            seen.add(k);
            int[] w = water.get(k);
            columns.add(new Column((int) column[0], (int) column[1], w[0], w[1]));
        }
        int centreCount = columns.size();
        for (Map.Entry<Long, int[]> entry : water.entrySet()) {
            if (seen.add(entry.getKey())) {
                columns.add(new Column(keyX(entry.getKey()), keyZ(entry.getKey()), entry.getValue()[0], entry.getValue()[1]));
            }
        }
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Column column : columns) {
            minX = Math.min(minX, column.x());
            minZ = Math.min(minZ, column.z());
            maxX = Math.max(maxX, column.x());
            maxZ = Math.max(maxZ, column.z());
        }
        return new Stream(nodeX * SPACING, (int) centre.get(0)[2], nodeZ * SPACING, end, columns, centreCount,
                tarns.size(), notches, minX, minZ, maxX, maxZ);
    }

    /** Merges a planned column: the lowest top and the lowest floor win where plans overlap. */
    private static void put(Map<Long, int[]> water, int x, int z, int top, int floor) {
        water.merge(key(x, z), new int[] {top, Math.min(top, floor)},
                (a, b) -> new int[] {Math.min(a[0], b[0]), Math.min(a[1], b[1])});
    }

    /**
     * Bounded priority flood from a pit over 4-connected lattice points: the cost of a point is the highest
     * height on the cheapest way there. The first point taken that lies lower than the pit is the outlet, its
     * cost the spill height. Null when the spill lies more than {@link #MAX_RISE} above the pit or no outlet
     * is found within {@link #MAX_FLOOD} points and {@link #FLOOD_RADIUS}. Ties go to the lower point, then to
     * the lower key, so the result does not depend on anything but the pit and the terrain.
     */
    private static Escape escape(Lattice lattice, int px, int pz, Bounds bounds, int maxFlood) {
        int pit = lattice.height(px, pz);
        PriorityQueue<long[]> queue = new PriorityQueue<>((a, b) -> a[0] != b[0] ? Long.compare(a[0], b[0])
                : a[1] != b[1] ? Long.compare(a[1], b[1]) : Long.compare(a[2], b[2]));
        Map<Long, Integer> cost = new HashMap<>();
        Set<Long> taken = new LinkedHashSet<>();
        long start = key(px, pz);
        cost.put(start, pit);
        queue.add(new long[] {pit, pit, start});
        while (!queue.isEmpty()) {
            long[] head = queue.poll();
            long node = head[2];
            if (taken.contains(node) || head[0] > cost.get(node)) continue;
            int spill = (int) head[0];
            if (spill - pit > bounds.maxRise() || taken.size() >= maxFlood) return null;
            if (head[1] < pit) {
                Tarn tarn = null;
                if (spill - pit > NOTCH) {
                    Set<Long> inside = new HashSet<>();
                    for (long point : taken) if (cost.get(point) < spill) inside.add(point);
                    tarn = new Tarn(Set.copyOf(inside), spill - 1 - NOTCH, spill);
                }
                taken.add(node);
                return new Escape(node, taken, tarn);
            }
            taken.add(node);
            int nx = keyX(node), nz = keyZ(node);
            for (int[] side : SIDES) {
                int mx = nx + side[0], mz = nz + side[1];
                if (Math.abs(mx - px) > bounds.floodRadius() || Math.abs(mz - pz) > bounds.floodRadius()) continue;
                long next = key(mx, mz);
                if (taken.contains(next)) continue;
                int height = lattice.height(mx, mz);
                int c = Math.max(spill, height);
                Integer known = cost.get(next);
                if (known == null || c < known) {
                    cost.put(next, c);
                    queue.add(new long[] {c, height, next});
                }
            }
        }
        return null;
    }

    /** Shortest 4-connected way from {@code from} to {@code to} over the given points (both included). */
    private static List<long[]> way(long[] from, long to, Set<Long> over) {
        long start = key((int) from[0], (int) from[1]);
        Map<Long, Long> parent = new HashMap<>();
        ArrayDeque<Long> queue = new ArrayDeque<>();
        parent.put(start, start);
        queue.add(start);
        while (!queue.isEmpty()) {
            long node = queue.poll();
            if (node == to) break;
            for (int[] side : SIDES) {
                long next = key(keyX(node) + side[0], keyZ(node) + side[1]);
                if (!over.contains(next) || parent.containsKey(next)) continue;
                parent.put(next, node);
                queue.add(next);
            }
        }
        List<long[]> way = new ArrayList<>();
        for (long node = to; ; node = parent.get(node)) {
            way.add(new long[] {keyX(node), keyZ(node)});
            if (node == start) break;
        }
        Collections.reverse(way);
        return way;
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
        private final Map<Long, Integer> heights = new HashMap<>();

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
