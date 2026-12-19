package io.github.codingjona.jonacraft.industry.logic;

/**
 * Shape of the water wheel's body and the pull it has on things touching it. Pure arithmetic, no
 * Minecraft types.
 *
 * <p>The wheel lies in a vertical plane. Positions in that plane are given as {@code (side, up)} relative
 * to the hub: {@code side} runs along world X for an axle along Z and along world Z for an axle along X,
 * {@code up} along world Y. The drawn wheel has a radius of 22 pixels around the centre of the hub, so it
 * reaches 14 pixels into the eight positions around the hub ("spots"), which are filled by body parts.
 * The twelve positions next to those, straight out from the 3x3 square ("ring"), are where flowing water
 * drives the wheel.
 *
 * <p>Turning direction, as drawn: right-handed around +Z for an axle along Z, right-handed around -X for an
 * axle along X; either way the top of the wheel moves towards negative {@code side}.
 */
public final class WheelGeometry {
    /** Radius of the wheel in blocks. */
    public static final double RADIUS = 22.0 / 16.0;
    /** Share of the rim speed that a touching entity is dragged along with. */
    public static final double CARRY = 0.7;
    /** Fastest drag in blocks per tick, whatever the wheel does. */
    public static final double MAX_CARRY_SPEED = 0.1;
    /** Largest change of velocity in one tick; below gravity, so the rising side never lifts anything. */
    public static final double MAX_PUSH = 0.05;

    private static final int[][] SPOTS = {{-1, -1}, {0, -1}, {1, -1}, {-1, 0}, {1, 0}, {-1, 1}, {0, 1}, {1, 1}};
    private static final int[][] RING = {
            {-1, -2}, {0, -2}, {1, -2}, {-1, 2}, {0, 2}, {1, 2},
            {-2, -1}, {-2, 0}, {-2, 1}, {2, -1}, {2, 0}, {2, 1}};
    /** Slice of the disc in the position above the hub, as {side0, up0, side1, up1} in pixels. */
    private static final int[][] EDGE = {{0, 0, 16, 12}, {3, 12, 13, 14}};
    /** Slice in the position diagonally above on the positive side: a symmetric staircase. */
    private static final int[][] CORNER = {{0, 0, 12, 2}, {0, 0, 10, 6}, {0, 0, 8, 8}, {0, 0, 6, 10}, {0, 0, 2, 12}};

    /** Whether {@code (side, up)} is one of the eight positions filled by the wheel's body. */
    public static boolean isSpot(int side, int up) {
        return side >= -1 && side <= 1 && up >= -1 && up <= 1 && (side != 0 || up != 0);
    }

    /** The eight body positions as {side, up}; a fresh array. */
    public static int[][] spots() { return copy(SPOTS); }

    /** The twelve positions where flowing water drives the wheel, as {side, up}; a fresh array. */
    public static int[][] ring() { return copy(RING); }

    /**
     * Boxes approximating the part of the disc inside body position {@code (side, up)}, each as
     * {side0, up0, side1, up1} in pixels (0..16) of that position. Empty for anything but a body position.
     */
    public static int[][] slice(int side, int up) {
        if (!isSpot(side, up)) return new int[0][];
        int[][] base = side != 0 && up != 0 ? CORNER : EDGE;
        int[][] boxes = new int[base.length][];
        for (int i = 0; i < base.length; i++) {
            int a0 = base[i][0], b0 = base[i][1], a1 = base[i][2], b1 = base[i][3];
            if (up == 0) {
                // The edge slice is authored for the position above; beside the hub it lies on its side.
                int swap = a0; a0 = b0; b0 = swap;
                swap = a1; a1 = b1; b1 = swap;
            }
            if (side < 0) {
                int low = 16 - a1;
                a1 = 16 - a0;
                a0 = low;
            }
            if (up < 0) {
                int low = 16 - b1;
                b1 = 16 - b0;
                b0 = low;
            }
            boxes[i] = new int[]{a0, b0, a1, b1};
        }
        return boxes;
    }

    /**
     * Velocity (blocks per tick, world axes) at which the wheel drags something at {@code (dx, dy, dz)}
     * from the centre of the hub: tangential, {@link #CARRY} of the wheel's own speed there, the distance
     * from the axle counted up to {@link #RADIUS} only and the result capped at {@link #MAX_CARRY_SPEED}.
     * All zero for a wheel at rest or values that are not finite.
     */
    public static void velocity(boolean axleAlongX, double dx, double dy, double dz, double degreesPerTick,
                                double[] out) {
        out[0] = out[1] = out[2] = 0.0;
        double side = axleAlongX ? dz : dx;
        if (!(Math.abs(side) < 1.0e6) || !(Math.abs(dy) < 1.0e6) || !(Math.abs(degreesPerTick) <= 360.0)) return;
        double radius = Math.sqrt(side * side + dy * dy);
        if (radius < 1.0e-9 || degreesPerTick == 0.0) return;
        double speed = Math.toRadians(degreesPerTick) * Math.min(radius, RADIUS) * CARRY;
        speed = Math.max(-MAX_CARRY_SPEED, Math.min(MAX_CARRY_SPEED, speed));
        double alongSide = -dy / radius * speed;
        double alongUp = side / radius * speed;
        out[axleAlongX ? 2 : 0] = alongSide;
        out[1] = alongUp;
    }

    /**
     * Change of velocity for one tick that drags something moving at {@code (vx, vy, vz)} towards the
     * wheel's {@link #velocity} at its place. It only ever pushes in the turning direction, by at most
     * {@link #MAX_PUSH}, and not at all once the thing already moves that fast that way, so repeated calls
     * cannot fling anything. Returns false (and zeros) when there is nothing to do.
     */
    public static boolean carry(boolean axleAlongX, double dx, double dy, double dz, double degreesPerTick,
                                double vx, double vy, double vz, double[] out) {
        velocity(axleAlongX, dx, dy, dz, degreesPerTick, out);
        double target = Math.sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2]);
        if (target < 1.0e-9 || !(Math.abs(vx) < 1.0e6) || !(Math.abs(vy) < 1.0e6) || !(Math.abs(vz) < 1.0e6)) {
            out[0] = out[1] = out[2] = 0.0;
            return false;
        }
        double along = (vx * out[0] + vy * out[1] + vz * out[2]) / target;
        double push = Math.min(MAX_PUSH, target - along);
        if (push <= 1.0e-9) {
            out[0] = out[1] = out[2] = 0.0;
            return false;
        }
        double scale = push / target;
        out[0] *= scale;
        out[1] *= scale;
        out[2] *= scale;
        return true;
    }

    private static int[][] copy(int[][] source) {
        int[][] result = new int[source.length][];
        for (int i = 0; i < source.length; i++) result[i] = source[i].clone();
        return result;
    }

    private WheelGeometry() {}
}
