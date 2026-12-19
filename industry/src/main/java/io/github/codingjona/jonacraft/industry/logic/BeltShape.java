package io.github.codingjona.jonacraft.industry.logic;

/**
 * Belt slope geometry, pure Java: how a placed belt shapes itself, when a slope goes back to flat, and where a
 * belt hands its front item. Everything follows {@link RotationNetwork#beltsJoin}, so items flow exactly where
 * rotation does.
 *
 * <p>Shaping works like rails, only where a line really ends. A belt becomes a climbing slope when a
 * same-direction belt (flat or climbing) lies one up and ahead, nothing lies directly above it, and nothing
 * in front of it on its own level would take its items. It becomes a descending slope when a same-direction
 * belt (flat or descending) lies one up and behind, nothing directly above it would take that belt's items,
 * and no same-direction belt lies behind it on its own level. So two lines stacked one block apart never
 * shape each other, in whichever order they are built.
 */
public final class BeltShape {
    public enum Shape { FLAT, UP, DOWN }

    /** A belt in a cell: its travel direction (one horizontal step) and its shape. */
    public record Belt(int fx, int fz, Shape shape) {
        public boolean faces(int x, int z) { return fx == x && fz == z; }
    }

    /** The world as far as belts are concerned. */
    public interface Grid {
        /** The belt in this cell, or null. */
        Belt belt(int x, int y, int z);
        /** Whether something other than a belt in this cell takes items (a machine, chute or container). */
        boolean takes(int x, int y, int z);
        /** Changes the shape of the belt in this cell (its items stay). */
        void shape(int x, int y, int z, Shape shape);
    }

    /** The rotation-network part of a belt of this shape travelling towards (fx, fz). */
    public static RotationNetwork.Part part(Shape shape, int fx, int fz) {
        return switch (shape) {
            case FLAT -> RotationNetwork.Part.BELT;
            case UP -> RotationNetwork.Part.slope(fx, fz);
            case DOWN -> RotationNetwork.Part.slope(-fx, -fz);
        };
    }

    /** Shape of a same-direction belt {@code forward} steps ahead and {@code up} steps up, or null. */
    private static Shape same(Grid grid, int x, int y, int z, int fx, int fz, int forward, int up) {
        Belt belt = grid.belt(x + fx * forward, y + up, z + fz * forward);
        return belt != null && belt.faces(fx, fz) ? belt.shape() : null;
    }

    private static boolean occupied(Grid grid, int x, int y, int z, int fx, int fz, int forward, int up) {
        int cx = x + fx * forward, cy = y + up, cz = z + fz * forward;
        return grid.belt(cx, cy, cz) != null || grid.takes(cx, cy, cz);
    }

    /** Whether a belt at (x, y, z) travelling towards (fx, fz) has the reason to climb. */
    public static boolean climbs(Grid grid, int x, int y, int z, int fx, int fz) {
        Shape ahead = same(grid, x, y, z, fx, fz, 1, 1);
        return (ahead == Shape.FLAT || ahead == Shape.UP) && same(grid, x, y, z, fx, fz, 0, 1) == null
                && !occupied(grid, x, y, z, fx, fz, 1, 0);
    }

    /** Whether a belt at (x, y, z) travelling towards (fx, fz) has the reason to descend. */
    public static boolean descends(Grid grid, int x, int y, int z, int fx, int fz) {
        Shape behind = same(grid, x, y, z, fx, fz, -1, 1);
        return (behind == Shape.FLAT || behind == Shape.DOWN) && !occupied(grid, x, y, z, fx, fz, 0, 1)
                && same(grid, x, y, z, fx, fz, -1, 0) == null;
    }

    /** Shape of a belt being placed (not sneaking) at (x, y, z) towards (fx, fz). */
    public static Shape placed(Grid grid, int x, int y, int z, int fx, int fz) {
        if (climbs(grid, x, y, z, fx, fz)) return Shape.UP;
        if (descends(grid, x, y, z, fx, fz)) return Shape.DOWN;
        return Shape.FLAT;
    }

    /** Whether a belt of this shape still has its reason (flat always does). */
    public static boolean keeps(Grid grid, int x, int y, int z, Belt belt) {
        return switch (belt.shape()) {
            case FLAT -> true;
            case UP -> climbs(grid, x, y, z, belt.fx(), belt.fz());
            case DOWN -> descends(grid, x, y, z, belt.fx(), belt.fz());
        };
    }

    /** Same-direction neighbours a placed or removed belt can affect: behind and ahead, on its level and one down. */
    private static final int[][] NEIGHBOURS = {{-1, -1}, {1, -1}, {-1, 0}, {1, 0}};

    /**
     * After a belt was placed (not sneaking) at (x, y, z): the same-direction flat belt one down behind or
     * ahead takes the slope it now has the reason for, and a neighbouring slope that lost its reason (a belt
     * now lies in front of a climbing one, or behind a descending one) goes back to flat. One pass, no chain.
     */
    public static void afterPlaced(Grid grid, int x, int y, int z, int fx, int fz) {
        for (int[] n : NEIGHBOURS) {
            int nx = x + fx * n[0], ny = y + n[1], nz = z + fz * n[0];
            Belt other = grid.belt(nx, ny, nz);
            if (other == null || !other.faces(fx, fz)) continue;
            if (other.shape() == Shape.FLAT) {
                if (n[1] != -1) continue;
                Shape shape = placed(grid, nx, ny, nz, fx, fz);
                if (shape != Shape.FLAT) grid.shape(nx, ny, nz, shape);
            } else if (!keeps(grid, nx, ny, nz, other)) {
                grid.shape(nx, ny, nz, Shape.FLAT);
            }
        }
    }

    /** After a belt travelling towards (fx, fz) was removed from (x, y, z): slopes that lost their reason go flat. */
    public static void afterRemoved(Grid grid, int x, int y, int z, int fx, int fz) {
        for (int[] n : NEIGHBOURS) {
            int nx = x + fx * n[0], ny = y + n[1], nz = z + fz * n[0];
            Belt other = grid.belt(nx, ny, nz);
            if (other == null || !other.faces(fx, fz) || other.shape() == Shape.FLAT) continue;
            if (!keeps(grid, nx, ny, nz, other)) grid.shape(nx, ny, nz, Shape.FLAT);
        }
    }

    /**
     * Where a belt at (x, y, z) hands its front item: {x, y, z} of the target cell, or null when nothing there
     * may take it. The cell in front (one up for a climbing belt); a belt there only when it joins this one
     * the way rotation does. When that cell is empty, a joining belt just below it (a descending slope).
     */
    public static int[] frontTarget(Grid grid, int x, int y, int z, Belt self) {
        RotationNetwork.Part me = part(self.shape(), self.fx(), self.fz());
        int cx = x + self.fx(), cz = z + self.fz();
        int cy = self.shape() == Shape.UP ? y + 1 : y;
        Belt there = grid.belt(cx, cy, cz);
        if (there != null) {
            return RotationNetwork.beltsJoin(me, part(there.shape(), there.fx(), there.fz()), self.fx(), cy - y, self.fz())
                    ? new int[]{cx, cy, cz} : null;
        }
        if (grid.takes(cx, cy, cz)) return new int[]{cx, cy, cz};
        Belt below = grid.belt(cx, cy - 1, cz);
        if (below != null && RotationNetwork.beltsJoin(me, part(below.shape(), below.fx(), below.fz()), self.fx(),
                cy - 1 - y, self.fz())) {
            return new int[]{cx, cy - 1, cz};
        }
        return null;
    }

    private BeltShape() {}
}
