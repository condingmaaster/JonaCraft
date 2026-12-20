package io.github.codingjona.jonacraft.industry.logic;

/**
 * Rotation power as a contract. Pure integer arithmetic, no Minecraft types.
 *
 * <p>A <em>source</em> offers a number of power units per tick. <em>Shafts</em> (and other sources, which
 * pass rotation through) transmit it along their own axis only. <em>Gearboxes</em> transmit it to all six
 * sides, so a network may branch, turn corners and close into loops. <em>Consumers</em> end a line and draw
 * what reaches them. <em>Belts</em> are small consumers that also pass rotation on to both horizontal axes,
 * so one shaft drives a whole belt line. A belt line runs as one and is charged by its length, not per
 * belt: {@link #lineCost} is one unit per started {@link #beltsPerPower()} belts (64 by default, so any line within the belt limit costs 1). The line
 * takes that cost once (twice on a line without machines, when the supply allows it) and the machines share
 * the rest equally; when the supply cannot pay the cost once, or the line is longer than the walk may follow,
 * no belt runs and the machines share the whole supply ({@link #beltPower}, {@link BeltLine}).
 * {@link #evaluate} walks outwards from one source over a {@link Grid} lookup and splits that source's
 * supply among the consumers it reaches.
 *
 * <p>Guarantees: the walk is iterative, visits every cell at most once (so a loop is one network, walked
 * once, and gives no more power than a line), follows a fixed order (axes X, Y, Z, negative direction
 * before positive, first found first served) and never holds more than {@link #MAX_NODES} cells other
 * than belts plus {@link #MAX_BELTS} belts; whatever lies beyond that is simply not reached. The shares of
 * all consumers add up to exactly the supply when at least one machine is reached, to at most two units
 * per belt on a line of belts only, and to nothing otherwise: power is never created. Several sources on one line are evaluated one by one and their shares add up at the
 * consumer (see {@link RotationIntake}).
 */
public final class RotationNetwork {
    /** Upper bound of cells other than belts in one evaluation, the source included. */
    public static final int MAX_NODES = 64;
    /**
     * Upper bound of belts in one evaluation, a budget of its own on top of {@link #MAX_NODES}. More belts
     * could never run anyway: each needs one unit and one source offers at most {@link #MAX_POWER}.
     */
    public static final int MAX_BELTS = 64;
    /** Array size of one evaluation. */
    public static final int MAX_CELLS = MAX_NODES + MAX_BELTS;
    /** Upper bound of the power one source may offer per tick. */
    public static final int MAX_POWER = 64;
    /** Run level of a belt line without machines when the supply covers twice the line cost: the fast speed. */
    public static final int BELT_DEMAND = 2;
    /** Default and bounds of belts paid for by one power unit. */
    public static final int DEFAULT_BELTS_PER_POWER = 64;
    private static volatile int beltsPerPower = DEFAULT_BELTS_PER_POWER;

    /** Belts one power unit pays for (see {@link #lineCost}). */
    public static int beltsPerPower() { return beltsPerPower; }

    /** Sets the belts per power unit from the config; clamped to 1..{@link #MAX_BELTS} (1 is one unit per belt). */
    public static void setBeltsPerPower(int value) { beltsPerPower = Math.max(1, Math.min(MAX_BELTS, value)); }

    /** Power a belt line of this length costs to run at all: one unit per started {@link #beltsPerPower()} belts. */
    public static int lineCost(int belts) {
        return belts <= 0 ? 0 : (belts + beltsPerPower - 1) / beltsPerPower;
    }

    public static final int AXIS_X = 0;
    public static final int AXIS_Y = 1;
    public static final int AXIS_Z = 2;
    /** A consumer with this axis accepts rotation from every side. */
    public static final int ANY_AXIS = -1;

    /**
     * {@link #SLOPE_POS} and {@link #SLOPE_NEG} are sloped belts: their surface climbs one block towards
     * +axis or -axis over their one block of length (axis X or Z).
     */
    public enum Kind { NONE, SHAFT, SOURCE, CONSUMER, GEARBOX, BELT, SLOPE_POS, SLOPE_NEG, CURVE, GEAR }

    /** The four horizontal steps in the order the curve code uses: north, east, south, west as (dx, dz). */
    private static final int[][] STEPS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    /** How the belts of one evaluation fare; the same for every belt of the line. */
    public enum BeltLine {
        /** No belts, or every belt gets its unit. */
        RUNNING,
        /** The supply is less than one unit per belt: the whole belt line stands still. */
        TOO_SLOW,
        /** The gears of the network contradict each other (see {@link GearStage}): nothing turns, the belts included. */
        GEAR_CONFLICT,
        /** The walk could not follow the whole line (one of the budgets ran out): the belt line stands still. */
        TOO_LONG
    }

    /**
     * Run level of every belt of a line (its speed in power units, as a belt reads it): 2 on a line without
     * machines when the supply covers twice the line cost, otherwise 1 when it covers the cost once,
     * otherwise 0 for all of them. The same for every belt, so a line never runs half and never flips between
     * belts. What the line takes from the supply is {@link #lineCharge}.
     */
    public static int beltPower(int supply, int belts, int machines) {
        if (belts <= 0) return 0;
        int cost = lineCost(belts);
        if (machines <= 0 && supply >= cost * BELT_DEMAND) return BELT_DEMAND;
        return supply >= cost ? 1 : 0;
    }

    /** What a belt line takes from the supply: its cost times its run level, 0 when it stands still. */
    public static int lineCharge(int supply, int belts, int machines) {
        return lineCost(belts) * beltPower(supply, belts, machines);
    }

    /**
     * What occupies one cell. Shafts and sources have a real axis; consumers may use {@link #ANY_AXIS}. A
     * reduction gear has an axis and {@code big}, the sign (+1 or -1) along that axis of the side of its big
     * wheel; every other part has {@code big} 0.
     */
    public record Part(Kind kind, int axis, int big) {
        public static final Part NONE = new Part(Kind.NONE, ANY_AXIS);

        /** Any part but a reduction gear. */
        public Part(Kind kind, int axis) { this(kind, axis, 0); }

        public Part {
            // A curve's code is its facing index times two plus its turn (0 left, 1 right).
            if (kind == Kind.CURVE ? (axis < 0 || axis > 7) : (kind == null || axis < ANY_AXIS || axis > AXIS_Z)) {
                throw new IllegalArgumentException("Invalid part");
            }
            if ((kind == Kind.SHAFT || kind == Kind.SOURCE) && axis == ANY_AXIS) {
                throw new IllegalArgumentException("Transmitting parts need an axis");
            }
            if ((kind == Kind.GEARBOX || kind == Kind.BELT) && axis != ANY_AXIS) {
                throw new IllegalArgumentException("Gearboxes and belts have no axis");
            }
            if ((kind == Kind.SLOPE_POS || kind == Kind.SLOPE_NEG) && axis != AXIS_X && axis != AXIS_Z) {
                throw new IllegalArgumentException("Sloped belts climb along X or Z");
            }
            if (kind == Kind.GEAR ? (axis == ANY_AXIS || (big != 1 && big != -1)) : big != 0) {
                throw new IllegalArgumentException("Only reduction gears have a big side, and they need an axis");
            }
        }

        /** A reduction gear on {@code axis} whose big wheel lies on the side {@code big} (+1 or -1) of it. */
        public static Part gear(int axis, int big) { return new Part(Kind.GEAR, axis, big); }

        /** A sloped belt whose surface climbs towards {@code (dx, dz)}, one of the four horizontal steps. */
        public static Part slope(int dx, int dz) {
            if (Math.abs(dx) + Math.abs(dz) != 1) throw new IllegalArgumentException("Invalid slope direction");
            int axis = dx != 0 ? AXIS_X : AXIS_Z;
            return new Part(dx + dz > 0 ? Kind.SLOPE_POS : Kind.SLOPE_NEG, axis);
        }

        /**
         * A flat curved belt travelling towards (fx, fz): fed from its left side when {@code left}, else from
         * its right side. It joins only the two neighbours it visually connects (see {@link #beltsJoin}).
         */
        public static Part curve(int fx, int fz, boolean left) {
            for (int i = 0; i < 4; i++) {
                if (STEPS[i][0] == fx && STEPS[i][1] == fz) return new Part(Kind.CURVE, i * 2 + (left ? 0 : 1));
            }
            throw new IllegalArgumentException("Invalid curve direction");
        }

        boolean curved() { return kind == Kind.CURVE; }

        /** Step (dx, dz) from a curve to its front cell. */
        int[] curveFront() { return STEPS[axis / 2]; }

        /** Step (dx, dz) from a curve to the cell on the side that feeds it. */
        int[] curveFeeder() {
            int[] f = curveFront();
            // Left of (fx, fz) is (fz, -fx); right is (-fz, fx).
            return axis % 2 == 0 ? new int[]{f[1], -f[0]} : new int[]{-f[1], f[0]};
        }

        /** Whether a curve connects to the neighbour at this step: its front and its feeding side only. */
        boolean curveTouches(int dx, int dz) {
            int[] f = curveFront();
            int[] s = curveFeeder();
            return (dx == f[0] && dz == f[1]) || (dx == s[0] && dz == s[1]);
        }

        /** A belt of any shape: flat, curved or sloped. */
        public boolean belt() { return kind == Kind.BELT || kind == Kind.CURVE || kind == Kind.SLOPE_POS || kind == Kind.SLOPE_NEG; }

        boolean sloped() { return kind == Kind.SLOPE_POS || kind == Kind.SLOPE_NEG; }

        /** Climbing direction of a sloped belt (0 for anything else). */
        int riseX() { return sloped() && axis == AXIS_X ? (kind == Kind.SLOPE_POS ? 1 : -1) : 0; }
        int riseZ() { return sloped() && axis == AXIS_Z ? (kind == Kind.SLOPE_POS ? 1 : -1) : 0; }

        /** The one gearbox part: it has no axis of its own. */
        public static final Part GEARBOX = new Part(Kind.GEARBOX, ANY_AXIS);
        /** The one belt part: a small consumer that passes rotation on along both horizontal axes. */
        public static final Part BELT = new Part(Kind.BELT, ANY_AXIS);

        public static Part shaft(int axis) { return new Part(Kind.SHAFT, axis); }
        public static Part source(int axis) { return new Part(Kind.SOURCE, axis); }
        /** A consumer that accepts rotation only from shafts lying on {@code axis} (its two faces on it). */
        public static Part consumer(int axis) { return new Part(Kind.CONSUMER, axis); }

        boolean transmits() { return kind == Kind.SHAFT || kind == Kind.SOURCE || kind == Kind.GEARBOX || kind == Kind.GEAR || belt(); }

        /** Whether this part draws a share of the supply. */
        boolean consumes() { return kind == Kind.CONSUMER || belt(); }

        /**
         * Whether this part passes rotation on along {@code along} to a part beside it on the same level: its
         * own axis, any for a gearbox, X or Z for a flat belt, the climbing axis for a sloped one.
         */
        boolean transmitsAlong(int along) {
            if (kind == Kind.GEARBOX) return true;
            if (kind == Kind.BELT || kind == Kind.CURVE) return along == AXIS_X || along == AXIS_Z;
            return transmits() && axis == along;
        }
    }

    /**
     * Whether two belts {@code (dx, dy, dz)} apart (b minus a, one horizontal step, dy -1..1) form one line.
     * Flat belts join any flat belt beside them on the same level. A sloped belt joins what lies at its low
     * end (one step against its climb, same level) and at its high end (one step along its climb, one up).
     * The rule is symmetric, so the walk finds the same line from either end.
     */
    public static boolean beltsJoin(Part a, Part b, int dx, int dy, int dz) {
        if (!a.belt() || !b.belt() || Math.abs(dx) + Math.abs(dz) != 1 || Math.abs(dy) > 1) return false;
        // A curve is always flat and joins only the two neighbours it connects: its front and its feeding side.
        if (a.curved() || b.curved()) {
            // Level only, except at the end of a slope (the top of a climb, the foot of a descent).
            if (dy != 0 && !a.sloped() && !b.sloped()) return false;
            if (a.curved() && !a.curveTouches(dx, dz)) return false;
            if (b.curved() && !b.curveTouches(-dx, -dz)) return false;
            return beltsJoin(a.curved() ? Part.BELT : a, b.curved() ? Part.BELT : b, dx, dy, dz);
        }
        if (!a.sloped() && !b.sloped()) return dy == 0;
        if (a.sloped() && !b.sloped()) return endOf(a, dx, dy, dz);
        if (!a.sloped()) return endOf(b, -dx, -dy, -dz);
        if (a.kind != b.kind || a.axis != b.axis) return false;
        // Two slopes climbing the same way: one sits at the high end of the other.
        return (dx == a.riseX() && dz == a.riseZ() && dy == 1) || (dx == -a.riseX() && dz == -a.riseZ() && dy == -1);
    }

    /** Whether the cell {@code (dx, dy, dz)} from a sloped belt is its low end or its high end. */
    private static boolean endOf(Part slope, int dx, int dy, int dz) {
        boolean low = dx == -slope.riseX() && dz == -slope.riseZ() && dy == 0;
        boolean high = dx == slope.riseX() && dz == slope.riseZ() && dy == 1;
        return low || high;
    }

    private static final int[][] HORIZONTAL = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

    /** Lookup of the part in a cell. Must answer {@link Part#NONE} (or null) for anything not loaded. */
    @FunctionalInterface public interface Grid {
        Part at(int x, int y, int z);
    }

    /** Outcome of one evaluation. Index 0 is the starting source; the rest follow in discovery order. */
    public static final class Result {
        private final int[] xs = new int[MAX_CELLS];
        private final int[] ys = new int[MAX_CELLS];
        private final int[] zs = new int[MAX_CELLS];
        private final Part[] parts = new Part[MAX_CELLS];
        private final int[] power = new int[MAX_CELLS];
        /** Gear stage of every node (for a reduction gear: the stage on its small side), see {@link GearStage}. */
        private final int[] gear = new int[MAX_CELLS];
        private int count;
        private boolean conflict;
        private boolean limited;
        private int consumers;
        private int belts;
        private int supply;
        private boolean truncated;
        private BeltLine beltLine = BeltLine.RUNNING;
        private int lineCharge;

        public int count() { return count; }
        public int x(int node) { return xs[node]; }
        public int y(int node) { return ys[node]; }
        public int z(int node) { return zs[node]; }
        public Kind kind(int node) { return parts[node].kind(); }
        /** Machines: their share. Belts: their run level (1 or 2, see {@link #beltPower}). Shafts, gearboxes and sources: the supply turning them. */
        public int power(int node) { return power[node]; }
        /** Machines and belts reached. */
        public int consumers() { return consumers; }
        /** Belts among {@link #consumers}. */
        public int belts() { return belts; }
        /** The supply after clamping to 0..{@link #MAX_POWER}. */
        public int supply() { return supply; }
        /** True when more connected parts existed than {@link #MAX_NODES} or {@link #MAX_BELTS} allows. */
        public boolean truncated() { return truncated; }
        /** Machines reached (consumers that are not belts). */
        public int machines() { return consumers - belts; }
        /** How the belt line fares; {@link BeltLine#RUNNING} also without belts. */
        public BeltLine beltLine() { return beltLine; }
        /** Power the belt line needs to run at all: {@link #lineCost} of its belts. */
        public int beltNeed() { return lineCost(belts); }

        /** What the belt line takes from the supply (cost times run level); 0 without belts or when it stands still. */
        public int lineCharge() { return lineCharge; }

        /** Sum of all machine shares and what the belt line takes: never more than the supply. */
        public int delivered() {
            int sum = lineCharge;
            for (int node = 0; node < count; node++) if (parts[node].kind() == Kind.CONSUMER) sum += power[node];
            return sum;
        }

        /**
         * Gear stage of a node: what a machine there multiplies its power by, as a power of two (see
         * {@link GearStage#force}). For a reduction gear the stage on its small side.
         */
        public int gear(int node) { return gear[node]; }
        /** True when the gears of the network contradict each other: one cell reached at two stages. Nothing is delivered then. */
        public boolean conflict() { return conflict; }
        /** True when a reduction gear was reached whose stage would pass {@link GearStage#MAX_STAGE}; it carries nothing on. */
        public boolean limited() { return limited; }
        /** Whether this node is a reduction gear that is past the limit (it turns nothing and passes nothing on). */
        public boolean overLimit(int node) {
            return parts[node].kind() == Kind.GEAR && (gear[node] < -GearStage.MAX_STAGE || gear[node] + 1 > GearStage.MAX_STAGE);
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
            if (part.consumes()) consumers++;
            if (part.belt()) belts++;
        }

        /**
         * Whether one more part of this kind fits its budget; marks the result truncated when not. Belts
         * beyond {@link #MAX_BELTS} are skipped (the walk goes on); other parts beyond {@link #MAX_NODES}
         * end the walk.
         */
        private boolean admit(Part part) {
            boolean fits = part.belt() ? belts < MAX_BELTS : count - belts < MAX_NODES;
            if (!fits) truncated = true;
            return fits;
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
            if (part.belt()) {
                // Belts: the four sides on the same level, and one level up and down for slopes.
                for (int[] step : HORIZONTAL) {
                    int axis = step[0] != 0 ? AXIS_X : AXIS_Z;
                    int sign = step[0] + step[1];
                    for (int dy = -1; dy <= 1; dy++) {
                        int nx = result.xs[next] + step[0];
                        int ny = result.ys[next] + dy;
                        int nz = result.zs[next] + step[1];
                        // A cell reached before is not walked again, but its stage must agree (checked before the skip).
                        int found = result.find(nx, ny, nz);
                        Part neighbour = found >= 0 ? result.parts[found] : partAt(grid, nx, ny, nz);
                        boolean joins;
                        if (neighbour.belt()) joins = beltsJoin(part, neighbour, step[0], dy, step[1]);
                        else if (dy != 0 || !part.transmitsAlong(axis)) joins = false;
                        else joins = neighbour.transmits() ? neighbour.transmitsAlong(axis)
                                : neighbour.kind() == Kind.CONSUMER && (neighbour.axis() == ANY_AXIS || neighbour.axis() == axis);
                        if (!joins) continue;
                        int stage = stageIn(neighbour, stageOut(part, result.gear[next], sign), sign);
                        if (found >= 0) {
                            if (result.gear[found] != stage) result.conflict = true;
                            continue;
                        }
                        if (!result.admit(neighbour)) {
                            if (neighbour.belt()) continue;
                            break search;
                        }
                        result.add(nx, ny, nz, neighbour);
                        result.gear[result.count - 1] = stage;
                    }
                }
                continue;
            }
            if (result.overLimit(next)) {
                // A reduction gear that would take the network past the limit carries nothing on.
                result.limited = true;
                continue;
            }
            for (int axis = AXIS_X; axis <= AXIS_Z; axis++) {
                if (!part.transmitsAlong(axis)) continue;
                for (int sign = -1; sign <= 1; sign += 2) {
                    int nx = result.xs[next] + (axis == AXIS_X ? sign : 0);
                    int ny = result.ys[next] + (axis == AXIS_Y ? sign : 0);
                    int nz = result.zs[next] + (axis == AXIS_Z ? sign : 0);
                    int found = result.find(nx, ny, nz);
                    Part neighbour = found >= 0 ? result.parts[found] : partAt(grid, nx, ny, nz);
                    boolean joins = neighbour.transmits() ? neighbour.transmitsAlong(axis)
                            : neighbour.kind() == Kind.CONSUMER && (neighbour.axis() == ANY_AXIS || neighbour.axis() == axis);
                    if (!joins) continue;
                    int stage = stageIn(neighbour, stageOut(part, result.gear[next], sign), sign);
                    if (found >= 0) {
                        if (result.gear[found] != stage) result.conflict = true;
                        continue;
                    }
                    if (!result.admit(neighbour)) {
                        if (neighbour.belt()) continue;
                        break search;
                    }
                    result.add(nx, ny, nz, neighbour);
                    result.gear[result.count - 1] = stage;
                }
            }
        }

        // The belt line runs as one: the same power for every belt, or none at all.
        int belts = result.belts;
        int machines = result.consumers - belts;
        // Gears that contradict each other jam the whole network: nothing is delivered, whatever the supply.
        boolean jammed = result.conflict;
        int perBelt = result.truncated || jammed ? 0 : beltPower(result.supply, belts, machines);
        if (belts > 0 && perBelt == 0) {
            result.beltLine = jammed ? BeltLine.GEAR_CONFLICT : result.truncated ? BeltLine.TOO_LONG : BeltLine.TOO_SLOW;
        }
        result.lineCharge = result.truncated || jammed ? 0 : lineCharge(result.supply, belts, machines);
        int left = result.supply - result.lineCharge;
        int share = machines == 0 ? 0 : left / machines;
        int remainder = machines == 0 ? 0 : left % machines;
        int offset = machines == 0 ? 0 : Math.floorMod(turn, machines);
        int seenMachines = 0;
        for (int node = 0; node < result.count; node++) {
            Kind kind = result.parts[node].kind();
            if (jammed) {
                result.power[node] = 0;
            } else if (kind == Kind.CONSUMER) {
                result.power[node] = share + (Math.floorMod(seenMachines - offset, machines) < remainder ? 1 : 0);
                seenMachines++;
            } else if (result.parts[node].belt()) {
                result.power[node] = perBelt;
            } else {
                result.power[node] = result.supply;
            }
        }
        return result;
    }

    /** The stage on leaving {@code part} in direction {@code sign} along its axis: a gear adds one towards its big wheel. */
    private static int stageOut(Part part, int stage, int sign) {
        return part.kind() == Kind.GEAR && sign == part.big() ? stage + 1 : stage;
    }

    /**
     * The stage of the cell {@code part} entered moving in direction {@code sign}: a gear reached from its big
     * side lies one stage lower on its small side (the stage a gear carries is that of its small side).
     */
    private static int stageIn(Part part, int stage, int sign) {
        return part.kind() == Kind.GEAR && -sign == part.big() ? stage - 1 : stage;
    }

    private static Part partAt(Grid grid, int x, int y, int z) {
        Part part = grid.at(x, y, z);
        return part == null ? Part.NONE : part;
    }

    private RotationNetwork() {}
}
