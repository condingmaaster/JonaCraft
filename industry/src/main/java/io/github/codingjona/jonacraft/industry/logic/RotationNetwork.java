package io.github.codingjona.jonacraft.industry.logic;

/**
 * Rotation power as a contract. Pure integer arithmetic, no Minecraft types.
 *
 * <p>A <em>source</em> offers a number of power units per tick. <em>Shafts</em> (and other sources, which
 * pass rotation through) transmit it along their own axis only. <em>Gearboxes</em> transmit it to all six
 * sides, so a network may branch, turn corners and close into loops. <em>Consumers</em> end a line and draw
 * what reaches them. {@link #evaluate} walks outwards from one source over a {@link Grid} lookup and
 * splits that source's supply among the consumers it reaches.
 *
 * <p>Guarantees: the walk is iterative, visits every cell at most once (so a loop is one network, walked
 * once, and gives no more power than a line), follows a fixed order (axes X, Y, Z, negative direction
 * before positive, first found first served) and never holds more than
 * {@link #MAX_NODES} cells; whatever lies beyond that is simply not reached. The shares of all consumers
 * add up to exactly the supply when at least one consumer is reached and to nothing otherwise: power is
 * never created. Several sources on one line are evaluated one by one and their shares add up at the
 * consumer (see {@link RotationIntake}).
 */
public final class RotationNetwork {
    /** Upper bound of cells in one evaluation, the source included. */
    public static final int MAX_NODES = 64;
    /** Upper bound of the power one source may offer per tick. */
    public static final int MAX_POWER = 64;

    public static final int AXIS_X = 0;
    public static final int AXIS_Y = 1;
    public static final int AXIS_Z = 2;
    /** A consumer with this axis accepts rotation from every side. */
    public static final int ANY_AXIS = -1;

    public enum Kind { NONE, SHAFT, SOURCE, CONSUMER, GEARBOX }

    /** What occupies one cell. Shafts and sources have a real axis; consumers may use {@link #ANY_AXIS}. */
    public record Part(Kind kind, int axis) {
        public static final Part NONE = new Part(Kind.NONE, ANY_AXIS);

        public Part {
            if (kind == null || axis < ANY_AXIS || axis > AXIS_Z) throw new IllegalArgumentException("Invalid part");
            if ((kind == Kind.SHAFT || kind == Kind.SOURCE) && axis == ANY_AXIS) {
                throw new IllegalArgumentException("Transmitting parts need an axis");
            }
            if (kind == Kind.GEARBOX && axis != ANY_AXIS) throw new IllegalArgumentException("A gearbox has no axis");
        }

        /** The one gearbox part: it has no axis of its own. */
        public static final Part GEARBOX = new Part(Kind.GEARBOX, ANY_AXIS);

        public static Part shaft(int axis) { return new Part(Kind.SHAFT, axis); }
        public static Part source(int axis) { return new Part(Kind.SOURCE, axis); }
        /** A consumer that accepts rotation only from shafts lying on {@code axis} (its two faces on it). */
        public static Part consumer(int axis) { return new Part(Kind.CONSUMER, axis); }

        boolean transmits() { return kind == Kind.SHAFT || kind == Kind.SOURCE || kind == Kind.GEARBOX; }

        /** Whether this part passes rotation on along {@code along}: its own axis, or any for a gearbox. */
        boolean transmitsAlong(int along) { return kind == Kind.GEARBOX || (transmits() && axis == along); }
    }

    /** Lookup of the part in a cell. Must answer {@link Part#NONE} (or null) for anything not loaded. */
    @FunctionalInterface public interface Grid {
        Part at(int x, int y, int z);
    }

    /** Outcome of one evaluation. Index 0 is the starting source; the rest follow in discovery order. */
    public static final class Result {
        private final int[] xs = new int[MAX_NODES];
        private final int[] ys = new int[MAX_NODES];
        private final int[] zs = new int[MAX_NODES];
        private final Part[] parts = new Part[MAX_NODES];
        private final int[] power = new int[MAX_NODES];
        private int count;
        private int consumers;
        private int supply;
        private boolean truncated;

        public int count() { return count; }
        public int x(int node) { return xs[node]; }
        public int y(int node) { return ys[node]; }
        public int z(int node) { return zs[node]; }
        public Kind kind(int node) { return parts[node].kind(); }
        /** Consumers: their share. Shafts, gearboxes and sources: the supply turning them. */
        public int power(int node) { return power[node]; }
        public int consumers() { return consumers; }
        /** The supply after clamping to 0..{@link #MAX_POWER}. */
        public int supply() { return supply; }
        /** True when more connected parts existed than {@link #MAX_NODES} allows. */
        public boolean truncated() { return truncated; }

        /** Sum of all consumer shares. */
        public int delivered() {
            int sum = 0;
            for (int node = 0; node < count; node++) if (parts[node].kind() == Kind.CONSUMER) sum += power[node];
            return sum;
        }

        /** Index of the node in the given cell, or -1. */
        public int find(int x, int y, int z) {
            for (int node = 0; node < count; node++) {
                if (xs[node] == x && ys[node] == y && zs[node] == z) return node;
            }
            return -1;
        }

        private void add(int x, int y, int z, Part part) {
            xs[count] = x;
            ys[count] = y;
            zs[count] = z;
            parts[count] = part;
            count++;
        }
    }

    /**
     * Evaluates the supply of the source in the given cell. A cell that holds no transmitting part gives
     * an empty result. {@code turn} rotates which consumers receive the indivisible remainder, so a
     * caller that passes a running counter is fair over time; any value is valid.
     */
    public static Result evaluate(Grid grid, int x, int y, int z, int supply, int turn) {
        Result result = new Result();
        Part start = partAt(grid, x, y, z);
        if (!start.transmits()) return result;
        result.supply = Math.max(0, Math.min(MAX_POWER, supply));
        result.add(x, y, z, start);

        // Breadth-first over a fixed-size array: 'next' is the read position, 'count' the write position.
        search:
        for (int next = 0; next < result.count; next++) {
            Part part = result.parts[next];
            if (!part.transmits()) continue;
            for (int axis = AXIS_X; axis <= AXIS_Z; axis++) {
                if (!part.transmitsAlong(axis)) continue;
                for (int sign = -1; sign <= 1; sign += 2) {
                    int nx = result.xs[next] + (axis == AXIS_X ? sign : 0);
                    int ny = result.ys[next] + (axis == AXIS_Y ? sign : 0);
                    int nz = result.zs[next] + (axis == AXIS_Z ? sign : 0);
                    if (result.find(nx, ny, nz) >= 0) continue;
                    Part neighbour = partAt(grid, nx, ny, nz);
                    boolean joins = neighbour.transmits() ? neighbour.transmitsAlong(axis)
                            : neighbour.kind() == Kind.CONSUMER && (neighbour.axis() == ANY_AXIS || neighbour.axis() == axis);
                    if (!joins) continue;
                    if (result.count >= MAX_NODES) {
                        result.truncated = true;
                        break search;
                    }
                    result.add(nx, ny, nz, neighbour);
                    if (neighbour.kind() == Kind.CONSUMER) result.consumers++;
                }
            }
        }

        int consumers = result.consumers;
        int share = consumers == 0 ? 0 : result.supply / consumers;
        int remainder = consumers == 0 ? 0 : result.supply % consumers;
        int offset = consumers == 0 ? 0 : Math.floorMod(turn, consumers);
        int seen = 0;
        for (int node = 0; node < result.count; node++) {
            if (result.parts[node].kind() == Kind.CONSUMER) {
                result.power[node] = share + (Math.floorMod(seen - offset, consumers) < remainder ? 1 : 0);
                seen++;
            } else {
                result.power[node] = result.supply;
            }
        }
        return result;
    }

    private static Part partAt(Grid grid, int x, int y, int z) {
        Part part = grid.at(x, y, z);
        return part == null ? Part.NONE : part;
    }

    private RotationNetwork() {}
}
