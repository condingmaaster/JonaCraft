package io.github.codingjona.jonacraft.furniture.logic;

/**
 * Box lists in model pixels (0..16 per block, y may exceed 16), authored for a piece whose front faces north.
 * Shared by the block shapes and the self-test, which compares them with the JSON models.
 */
public final class Boxes {
    public static final double[][] SHELF_UNIT = {
            {0, 0, 2, 1, 16, 16}, {15, 0, 2, 16, 16, 16}, {1, 15, 2, 15, 16, 16}, {1, 0, 3, 15, 2, 16},
            {1, 8, 3, 15, 9, 15}, {1, 2, 15, 15, 15, 16}};
    public static final double[][] DRAWER_CHEST = {{0, 15, 1, 16, 16, 16}, {1, 2, 1, 15, 15, 16}, {1, 0, 2, 15, 2, 16}};
    public static final double[][] SIDE_TABLE = {
            {1, 12, 1, 15, 14, 15}, {3, 4, 3, 13, 5, 13},
            {2, 0, 2, 4, 12, 4}, {12, 0, 2, 14, 12, 4}, {2, 0, 12, 4, 12, 14}, {12, 0, 12, 14, 12, 14}};
    public static final double[][] CHAIR = {
            {3, 8, 2, 13, 10, 11}, {3, 0, 3, 5, 8, 5}, {11, 0, 3, 13, 8, 5},
            {3, 0, 11, 5, 20, 13}, {11, 0, 11, 13, 20, 13}, {5, 14, 12, 11, 19, 13}, {5, 8, 11, 11, 10, 13}};
    public static final double[][] WALL_SHELF = {{0, 8, 9, 16, 10, 16}, {3, 3, 15, 4, 8, 16}, {12, 3, 15, 13, 8, 16},
            {3, 7, 10, 4, 8, 15}, {12, 7, 10, 13, 8, 15}};
    /** Dining table running along x: the part every state has, then the legs of the low-x and high-x end. */
    public static final double[][] TABLE_TOP = {{0, 14, 0, 16, 16, 16}, {0, 12, 2, 16, 14, 3}, {0, 12, 13, 16, 14, 14}};
    public static final double[][] TABLE_LEGS_NEG = {{1, 0, 1, 3, 14, 3}, {1, 0, 13, 3, 14, 15}, {1, 12, 3, 2, 14, 13}};
    public static final double[][] TABLE_LEGS_POS = mirrorX(TABLE_LEGS_NEG);
    /** Seat surface of the chair in pixels above the block floor. */
    public static final double CHAIR_SEAT_HEIGHT = 10;

    private Boxes() {
    }

    /** Rotates a north-facing box list clockwise (seen from above) in quarter turns: 1 turns north to east. */
    public static double[][] rotate(double[][] boxes, int quarterTurns) {
        double[][] out = new double[boxes.length][];
        for (int i = 0; i < boxes.length; i++) {
            double[] b = boxes[i].clone();
            for (int turn = 0; turn < Math.floorMod(quarterTurns, 4); turn++) {
                double x0 = 16 - b[5];
                double z0 = b[0];
                double x1 = 16 - b[2];
                double z1 = b[3];
                b = new double[] {x0, b[1], z0, x1, b[4], z1};
            }
            out[i] = b;
        }
        return out;
    }

    public static double[][] mirrorX(double[][] boxes) {
        double[][] out = new double[boxes.length][];
        for (int i = 0; i < boxes.length; i++) {
            double[] b = boxes[i];
            out[i] = new double[] {16 - b[3], b[1], b[2], 16 - b[0], b[4], b[5]};
        }
        return out;
    }

    public static double[][] concat(double[][]... lists) {
        int n = 0;
        for (double[][] list : lists) {
            n += list.length;
        }
        double[][] out = new double[n][];
        int i = 0;
        for (double[][] list : lists) {
            for (double[] b : list) {
                out[i++] = b;
            }
        }
        return out;
    }

    /** Quarter turns for a horizontal facing name; north is the authored direction. */
    public static int turns(String facing) {
        return switch (facing) {
            case "north" -> 0;
            case "east" -> 1;
            case "south" -> 2;
            case "west" -> 3;
            default -> throw new IllegalArgumentException(facing);
        };
    }
}
