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
 *
 * <p>Curves: a flat belt becomes a quarter-turn curve ({@link Shape#CURVE_LEFT} when it is fed from its left
 * side, {@link Shape#CURVE_RIGHT} from its right) when exactly one belt feeds it from a side and none feeds
 * it from behind ({@link #curveFor}). With feeders on both sides (a T that merges) or one behind, it stays
 * straight. A curve is always flat: slope shaping has priority, so a belt that climbs or descends never
 * curves. Whenever a belt is placed or removed the flat and curved belts next to it are reshaped by the
 * same rule, which depends only on which belts point into a cell, so the result does not depend on the
 * order the belts were built in. Sneaking places a straight belt and changes nothing around it.
 */
public final class BeltShape {
    public enum Shape { FLAT, UP, DOWN, CURVE_LEFT, CURVE_RIGHT }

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
            case CURVE_LEFT -> RotationNetwork.Part.curve(fx, fz, true);
            case CURVE_RIGHT -> RotationNetwork.Part.curve(fx, fz, false);
        };
    }

    /** Whether a belt of this shape lies flat on its level (flat or curved). */
    public static boolean level(Shape shape) { return shape == Shape.FLAT || shape == Shape.CURVE_LEFT || shape == Shape.CURVE_RIGHT; }

    /**
     * Whether the belt at (x + dx, y + up, z + dz) travelling towards (tx, tz) hands its items to the cell
     * (x, y, z): a level belt or a descending slope (its low end is on its own level) on the same level, a
     * climbing slope one down (its high end is one up).
     */
    private static boolean points(Grid grid, int x, int y, int z, int dx, int up, int dz, int tx, int tz) {
        Belt belt = grid.belt(x + dx, y + up, z + dz);
        if (belt == null || !belt.faces(tx, tz)) return false;
        return up == 0 ? level(belt.shape()) || belt.shape() == Shape.DOWN : belt.shape() == Shape.UP;
    }

    /**
     * Shape a level belt at (x, y, z) travelling towards (fx, fz) takes: a curve when exactly one belt feeds
     * it from a side (one on its own level pointing into it) and none feeds it from behind (on its level, or
     * a climbing slope ending at it), else flat. Independent of its current shape and of the build order.
     */
    public static Shape curveFor(Grid grid, int x, int y, int z, int fx, int fz) {
        if (points(grid, x, y, z, -fx, 0, -fz, fx, fz) || points(grid, x, y, z, -fx, -1, -fz, fx, fz)) {
            return Shape.FLAT;
        }
        // Left of (fx, fz) is (fz, -fx), right is (-fz, fx); a feeder there travels towards (-dx, -dz).
        boolean left = points(grid, x, y, z, fz, 0, -fx, -fz, fx) || points(grid, x, y, z, fz, -1, -fx, -fz, fx);
        boolean right = points(grid, x, y, z, -fz, 0, fx, fz, -fx) || points(grid, x, y, z, -fz, -1, fx, fz, -fx);
        if (left == right) return Shape.FLAT;
        return left ? Shape.CURVE_LEFT : Shape.CURVE_RIGHT;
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

    /** Whether the cell holds a level belt that travels across (fx, fz): the top of a slope that turns there. */
    private static boolean turnsAway(Grid grid, int x, int y, int z, int fx, int fz) {
        Belt belt = grid.belt(x, y, z);
        return belt != null && level(belt.shape()) && belt.fx() * fx + belt.fz() * fz == 0;
    }

    /** Whether a belt at (x, y, z) travelling towards (fx, fz) has the reason to climb. */
    public static boolean climbs(Grid grid, int x, int y, int z, int fx, int fz) {
        Shape ahead = same(grid, x, y, z, fx, fz, 1, 1);
        boolean top = ahead == Shape.UP || (ahead != null && level(ahead)) || turnsAway(grid, x + fx, y + 1, z + fz, fx, fz);
        return top && same(grid, x, y, z, fx, fz, 0, 1) == null && !occupied(grid, x, y, z, fx, fz, 1, 0);
    }

    /** Whether a belt at (x, y, z) travelling towards (fx, fz) has the reason to descend. */
    public static boolean descends(Grid grid, int x, int y, int z, int fx, int fz) {
        Shape behind = same(grid, x, y, z, fx, fz, -1, 1);
        return (behind == Shape.DOWN || (behind != null && level(behind))) && !occupied(grid, x, y, z, fx, fz, 0, 1)
                && same(grid, x, y, z, fx, fz, -1, 0) == null;
    }

    /** Shape of a belt being placed (not sneaking) at (x, y, z) towards (fx, fz). */
    public static Shape placed(Grid grid, int x, int y, int z, int fx, int fz) {
        if (climbs(grid, x, y, z, fx, fz)) return Shape.UP;
        if (descends(grid, x, y, z, fx, fz)) return Shape.DOWN;
        return curveFor(grid, x, y, z, fx, fz);
    }

    /** Whether a belt of this shape still has its reason (flat always does). */
    public static boolean keeps(Grid grid, int x, int y, int z, Belt belt) {
        return switch (belt.shape()) {
            case FLAT, CURVE_LEFT, CURVE_RIGHT -> true;
            case UP -> climbs(grid, x, y, z, belt.fx(), belt.fz());
            case DOWN -> descends(grid, x, y, z, belt.fx(), belt.fz());
        };
    }

    /** The four horizontal steps. */
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /**
     * Reshapes the flat and curved belts on the four sides of (x, y, z) by {@link #curveFor}: after a belt
     * was placed or removed there, those are the only belts whose feeders changed. Slopes are left alone.
     */
    private static void reshapeCurves(Grid grid, int x, int y, int z) {
        for (int[] side : SIDES) {
            int nx = x + side[0], nz = z + side[1];
            Belt other = grid.belt(nx, y, nz);
            if (other == null || !level(other.shape())) continue;
            Shape shape = curveFor(grid, nx, y, nz, other.fx(), other.fz());
            if (shape != other.shape()) grid.shape(nx, y, nz, shape);
        }
    }

    /**
     * The level belts whose {@link #curveFor} reads the cell (x, y, z) travelling towards (fx, fz): the cell in
     * front of it on its own level (it may feed that one from behind or from a side) and the one in front one
     * up (a climbing slope ends there). Nothing else looks at this cell, so after a belt appeared, vanished or
     * changed between level and sloping, these are the only curves that can be out of date.
     */
    private static void reshapeAhead(Grid grid, int x, int y, int z, int fx, int fz) {
        for (int up = 0; up <= 1; up++) {
            int nx = x + fx, ny = y + up, nz = z + fz;
            Belt other = grid.belt(nx, ny, nz);
            if (other == null || !level(other.shape())) continue;
            Shape shape = curveFor(grid, nx, ny, nz, other.fx(), other.fz());
            if (shape != other.shape()) grid.shape(nx, ny, nz, shape);
        }
    }

    /** Same-direction neighbours a placed or removed belt can affect: behind and ahead, on its level and one down. */
    private static final int[][] NEIGHBOURS = {{-1, -1}, {1, -1}, {-1, 0}, {1, 0}};

    /**
     * Reshapes the same-direction neighbours around a belt that was placed or removed at (x, y, z): a flat belt
     * one down behind or ahead takes the slope it now has the reason for ({@code placing} only), and a slope
     * that lost its reason goes back to a level shape. One pass over the slopes, no chain. Then every cell
     * whose shape moved between level and sloping, and the changed cell itself, reshape the curves that read
     * them ({@link #reshapeAhead}), and the four sides of the changed cell are reshaped as well, so a straight
     * belt that should have been a curve (or the other way round) is fixed whatever the order was.
     */
    private static void settle(Grid grid, int x, int y, int z, int fx, int fz, boolean placing) {
        java.util.List<int[]> moved = new java.util.ArrayList<>(6);
        for (int[] n : NEIGHBOURS) {
            int nx = x + fx * n[0], ny = y + n[1], nz = z + fz * n[0];
            Belt other = grid.belt(nx, ny, nz);
            if (other == null || !other.faces(fx, fz)) continue;
            reshapeSlope(grid, nx, ny, nz, other, placing && n[1] == -1, moved);
        }
        // Belts one down on the sides that run into this cell: a climbing slope that turns at its top.
        for (int[] side : SIDES) {
            if (side[0] * fx + side[1] * fz != 0) continue;
            int nx = x + side[0], ny = y - 1, nz = z + side[1];
            Belt other = grid.belt(nx, ny, nz);
            if (other == null || !other.faces(-side[0], -side[1])) continue;
            reshapeSlope(grid, nx, ny, nz, other, placing, moved);
        }
        reshapeCurves(grid, x, y, z);
        reshapeAhead(grid, x, y, z, fx, fz);
        for (int[] cell : moved) reshapeAhead(grid, cell[0], cell[1], cell[2], cell[3], cell[4]);
    }

    /** A slope that lost its reason goes level; a level belt one down takes the slope it now has the reason for. */
    private static void reshapeSlope(Grid grid, int nx, int ny, int nz, Belt other, boolean mayClimb, java.util.List<int[]> moved) {
        if (level(other.shape())) {
            if (!mayClimb) return;
            Shape shape = placed(grid, nx, ny, nz, other.fx(), other.fz());
            if (shape == other.shape() || level(shape)) return;
            grid.shape(nx, ny, nz, shape);
        } else if (!keeps(grid, nx, ny, nz, other)) {
            grid.shape(nx, ny, nz, curveFor(grid, nx, ny, nz, other.fx(), other.fz()));
        } else {
            return;
        }
        moved.add(new int[]{nx, ny, nz, other.fx(), other.fz()});
    }

    /**
     * After a belt was placed (not sneaking) at (x, y, z): the same-direction flat belt one down behind or
     * ahead takes the slope it now has the reason for, and a neighbouring slope that lost its reason (a belt
     * now lies in front of a climbing one, or behind a descending one) goes back to flat. Curves that read
     * the placed or a reshaped belt are reshaped too ({@link #settle}). One pass, no chain.
     */
    public static void afterPlaced(Grid grid, int x, int y, int z, int fx, int fz) {
        settle(grid, x, y, z, fx, fz, true);
    }

    /** After a belt travelling towards (fx, fz) was removed from (x, y, z): slopes that lost their reason go flat. */
    public static void afterRemoved(Grid grid, int x, int y, int z, int fx, int fz) {
        settle(grid, x, y, z, fx, fz, false);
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
