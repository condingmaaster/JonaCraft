package io.github.codingjona.jonacraft.furniture.logic;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Groups of connected shelf units, in plane coordinates as seen from the front: {@code col} grows to the right,
 * {@code row} grows upwards, the clicked shelf is at (0, 0). Pure logic, no Minecraft classes.
 *
 * <p>Screen window rule: a vanilla chest screen has at most six rows, one shelf per row. The group's bounding box is
 * cut into tiles aligned to its top-left corner; a tile is {@code min(height, 6)} shelves high and
 * {@code max(1, 6 / tileHeight)} shelves wide (one row of up to 6, two rows of 3, three rows of 2, otherwise one
 * column). Opening any shelf opens the members of its tile, top row first, each row from left to right. Groups of up to
 * six shelves that fit one tile therefore open as one screen.
 */
public final class ShelfGroups {
    /** Discovery stops after this many members (breadth first from the clicked shelf). */
    public static final int MAX_GROUP = 64;
    public static final int MAX_WINDOW = 6;
    public static final int SLOTS_PER_SHELF = 9;

    @FunctionalInterface
    public interface Membership {
        boolean isMember(int col, int row);
    }

    private ShelfGroups() {
    }

    /** Breadth-first search without recursion; returns at most {@code max} cells, the start cell first. */
    public static List<int[]> discover(Membership membership, int max) {
        List<int[]> found = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[] {0, 0});
        seen.add(key(0, 0));
        int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty() && found.size() < max) {
            int[] cell = queue.poll();
            found.add(cell);
            for (int[] step : steps) {
                int c = cell[0] + step[0];
                int r = cell[1] + step[1];
                if (seen.add(key(c, r)) && membership.isMember(c, r)) {
                    queue.add(new int[] {c, r});
                }
            }
        }
        return found;
    }

    /** The members of the clicked cell's tile in screen order; always contains the clicked cell. */
    public static List<int[]> window(List<int[]> group, int clickedCol, int clickedRow) {
        int minCol = Integer.MAX_VALUE;
        int minRow = Integer.MAX_VALUE;
        int maxRow = Integer.MIN_VALUE;
        for (int[] cell : group) {
            minCol = Math.min(minCol, cell[0]);
            minRow = Math.min(minRow, cell[1]);
            maxRow = Math.max(maxRow, cell[1]);
        }
        int tileHeight = Math.min(maxRow - minRow + 1, MAX_WINDOW);
        int tileWidth = Math.max(1, MAX_WINDOW / tileHeight);
        int tileCol = Math.floorDiv(clickedCol - minCol, tileWidth);
        int tileRow = Math.floorDiv(maxRow - clickedRow, tileHeight);
        List<int[]> out = new ArrayList<>();
        for (int[] cell : group) {
            if (Math.floorDiv(cell[0] - minCol, tileWidth) == tileCol
                    && Math.floorDiv(maxRow - cell[1], tileHeight) == tileRow) {
                out.add(cell);
            }
        }
        out.sort(Comparator.<int[]>comparingInt(cell -> -cell[1]).thenComparingInt(cell -> cell[0]));
        return out;
    }

    /** Which member of a window holds compound slot {@code slot}. */
    public static int member(int slot) {
        return slot / SLOTS_PER_SHELF;
    }

    /** The member's own slot for compound slot {@code slot}. */
    public static int local(int slot) {
        return slot % SLOTS_PER_SHELF;
    }

    private static long key(int col, int row) {
        return ((long) col << 32) ^ (row & 0xFFFFFFFFL);
    }
}
