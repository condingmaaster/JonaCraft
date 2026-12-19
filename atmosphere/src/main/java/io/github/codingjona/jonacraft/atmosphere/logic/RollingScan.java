package io.github.codingjona.jonacraft.atmosphere.logic;

/**
 * Rolling column scan around a moving centre. Every column offset of the (2r+1) x (2r+1) square is visited exactly
 * once per pass, in a scattered order (index = step x stride mod count, with a stride coprime to the count near
 * the golden ratio), so any part of a pass already covers the whole square thinly instead of sweeping it row by
 * row. The caller adds the offsets to the current centre, so the scan follows the player without restarting.
 * No allocation.
 */
public final class RollingScan {
    private final int radius;
    private final int side;
    private final int count;
    private final int stride;
    private int cursor;
    private int pass;

    public RollingScan(int radius) {
        if (radius < 1 || radius > 64) throw new IllegalArgumentException("radius");
        this.radius = radius;
        this.side = 2 * radius + 1;
        this.count = side * side;
        this.stride = strideFor(count);
    }

    /** A step near count / golden ratio that shares no factor with the count, so one pass is a permutation. */
    static int strideFor(int count) {
        int stride = Math.max(1, (int) Math.round(count * 0.6180339887498949));
        while (gcd(stride, count) != 1) stride++;
        return stride;
    }

    private static int gcd(int a, int b) {
        while (b != 0) {
            int t = a % b;
            a = b;
            b = t;
        }
        return a;
    }

    /** Next column index in {@code 0..columnCount()-1}; completes a pass after {@link #columnCount()} calls. */
    public int next() {
        int index = (int) ((long) cursor * stride % count);
        if (++cursor == count) {
            cursor = 0;
            pass++;
        }
        return index;
    }

    /** X offset of a column index, {@code -radius..radius}. */
    public int dx(int index) {
        return index % side - radius;
    }

    /** Z offset of a column index, {@code -radius..radius}. */
    public int dz(int index) {
        return index / side - radius;
    }

    /** Number of completed passes (the id of the pass in progress). */
    public int pass() {
        return pass;
    }

    public int columnCount() {
        return count;
    }

    public int radius() {
        return radius;
    }

    public void reset() {
        cursor = 0;
        pass = 0;
    }
}
