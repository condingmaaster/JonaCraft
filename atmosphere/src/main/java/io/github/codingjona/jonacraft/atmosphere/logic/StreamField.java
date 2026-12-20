package io.github.codingjona.jonacraft.atmosphere.logic;

/**
 * What the rolling scan has found of moving water around the player, grouped into 4 x 4 x 4 block cells.
 * <p>
 * A column counts when its surface block (the first block below the heightmap top that is not leaves, a plant or
 * air) is moving water, i.e. a water cell that is not a source: the steps of a mountain stream, water running
 * down a slope, falling water. Still water (lakes, rivers, the sea, the flat source stretches of a stream) has no
 * moving cells and stays silent. The number of moving cells stacked from the surface down decides the kind:
 * 1-2 cells are a small step (babble), {@link #RUSH_MIN_CELLS} or more are a small waterfall (rush), counted at
 * the bottom of the fall where the water lands (at most {@link #MAX_FALL_SCAN} blocks below the lip).
 * <p>
 * Cells live for two scan passes after their last sighting, so the field follows the player and forgets dried-up
 * or distant water by itself. The table has a fixed size; when it is full the cell farthest from the listener
 * gives way. Pure Java, fixed arrays, no allocation after construction.
 */
public final class StreamField {
    /** Scan radius around the player (columns), the scan is a (2r+1)^2 square. */
    public static final int RADIUS = 20;
    /** Columns looked at per client tick: a full pass of 1681 columns takes 53 ticks (2.6 s). */
    public static final int COLUMNS_PER_TICK = 32;
    /** Blocks of leaves, plants or air skipped below the heightmap top before giving up on a column. */
    public static final int MAX_CANOPY_SKIP = 6;
    /** Moving water cells counted downwards from the surface; a taller fall counts as this tall. */
    public static final int MAX_FALL_SCAN = 12;
    /** Worst case reads of one column: heightmap, surface block, canopy skip, the cells below the surface. */
    public static final int WORST_COLUMN_LOOKUPS = 2 + MAX_CANOPY_SKIP + MAX_FALL_SCAN;
    /** Hard cap of block and heightmap reads per client tick. */
    public static final int LOOKUPS_PER_TICK = 200;
    /** Cells are 4 blocks on each side. */
    public static final int CELL_SHIFT = 2;
    public static final int MAX_CELLS = 48;
    /** Moving cells from the surface down that make a small waterfall instead of a step. */
    public static final int RUSH_MIN_CELLS = 3;
    /** Fall height (moving cells) at which the rush is at full strength. */
    public static final int RUSH_FULL_CELLS = 8;
    /** Babble weight of a cell (sum over its columns) at which the babble is at full strength. */
    public static final double BABBLE_FULL_WEIGHT = 6.0;
    /** Weight of a column with one moving cell; two stacked moving cells (a 2-block step) count 1.5. */
    public static final double STEP_WEIGHT = 1.0;
    public static final double DOUBLE_STEP_WEIGHT = 1.5;
    /** Audible ranges in blocks; equal to {@code attenuation_distance} in sounds.json (checked by the self-test). */
    public static final int BABBLE_RANGE = 16;
    public static final int RUSH_RANGE = 28;

    /** Result codes of a {@link ColumnProbe}. */
    public static final int COVER = 0;
    public static final int SOLID = 1;
    public static final int STILL_WATER = 2;
    public static final int MOVING_WATER = 3;

    public enum Kind {
        BABBLE(BABBLE_RANGE, AtmosphereIds.STREAM_BABBLE),
        RUSH(RUSH_RANGE, AtmosphereIds.STREAM_RUSH);

        private final int range;
        private final String soundEvent;

        Kind(int range, String soundEvent) {
            this.range = range;
            this.soundEvent = soundEvent;
        }

        public int range() { return range; }
        public String soundEvent() { return soundEvent; }
    }

    /**
     * Classifies one block for the column walk: {@link #COVER} (air, leaves, plants, anything without collision),
     * {@link #SOLID}, {@link #STILL_WATER} (a water source, also waterlogged blocks) or {@link #MOVING_WATER}.
     */
    public interface ColumnProbe {
        int classify(int x, int y, int z);
    }

    private final boolean[] used = new boolean[MAX_CELLS];
    /** Cells a voice is anchored to: never evicted for a newcomer (they still expire when unseen). */
    private final boolean[] pinned = new boolean[MAX_CELLS];
    private final Kind[] kind = new Kind[MAX_CELLS];
    private final long[] key = new long[MAX_CELLS];
    private final int[] cellPass = new int[MAX_CELLS];
    /** Babble: sum of column weights; rush: tallest fall. Current pass and the pass before. */
    private final double[] current = new double[MAX_CELLS];
    private final double[] previous = new double[MAX_CELLS];
    private final double[] sumX = new double[MAX_CELLS];
    private final double[] sumY = new double[MAX_CELLS];
    private final double[] sumZ = new double[MAX_CELLS];
    private final double[] sumWeight = new double[MAX_CELLS];
    private final double[] posX = new double[MAX_CELLS];
    private final double[] posY = new double[MAX_CELLS];
    private final double[] posZ = new double[MAX_CELLS];
    private double listenerX;
    private double listenerY;
    private double listenerZ;
    private int pass;
    private int lastTop;

    /** Call once per tick before the scan: listener position and the scan pass in progress. */
    public void beginTick(double x, double y, double z, int scanPass) {
        listenerX = x;
        listenerY = y;
        listenerZ = z;
        pass = scanPass;
    }

    /**
     * Walks one column down from {@code top} (the block below the heightmap surface): skips at most
     * {@link #MAX_CANOPY_SKIP} blocks of cover, then, if the first other block is moving water, counts the moving
     * water cells from there down (at most {@link #MAX_FALL_SCAN}). Every read goes through the budget; a column
     * started with {@link ScanBudget#startColumn} always fits. Returns the number of moving cells (0: nothing
     * that moves); {@link #lastTop()} is then the y of the uppermost one.
     */
    public int scanColumn(ColumnProbe probe, ScanBudget budget, int x, int top, int z) {
        int y = top;
        int kindAt = COVER;
        for (int skipped = 0; skipped <= MAX_CANOPY_SKIP; skipped++, y--) {
            if (!budget.lookup()) return 0;
            kindAt = probe.classify(x, y, z);
            if (kindAt != COVER) break;
        }
        if (kindAt != MOVING_WATER) return 0;
        lastTop = y;
        int moving = 1;
        while (moving < MAX_FALL_SCAN) {
            if (!budget.lookup()) break;
            if (probe.classify(x, y - moving, z) != MOVING_WATER) break;
            moving++;
        }
        return moving;
    }

    /** Surface y of the column last reported by {@link #scanColumn}. */
    public int lastTop() {
        return lastTop;
    }

    /**
     * Records one column with {@code moving} moving water cells whose uppermost cell is at {@code top}. Babble is
     * anchored at the surface, rush at the lowest moving cell counted: the landing for falls up to
     * {@link #MAX_FALL_SCAN} blocks, {@link #MAX_FALL_SCAN} blocks below the lip for taller ones (the walk stops
     * there). Columns without moving water are ignored.
     */
    public void observe(int x, int top, int z, int moving) {
        if (moving <= 0) return;
        boolean rush = moving >= RUSH_MIN_CELLS;
        Kind k = rush ? Kind.RUSH : Kind.BABBLE;
        int y = rush ? top - moving + 1 : top;
        long id = key(k, x >> CELL_SHIFT, y >> CELL_SHIFT, z >> CELL_SHIFT);
        int cell = find(id);
        if (cell < 0) cell = allocate(k, id, x + 0.5, y + 0.5, z + 0.5);
        if (cell < 0) return;
        if (cellPass[cell] != pass) {
            previous[cell] = cellPass[cell] == pass - 1 ? current[cell] : 0.0;
            current[cell] = 0.0;
            sumX[cell] = sumY[cell] = sumZ[cell] = sumWeight[cell] = 0.0;
            cellPass[cell] = pass;
        }
        double weight;
        if (rush) {
            weight = moving;
            current[cell] = Math.max(current[cell], moving);
        } else {
            weight = moving >= 2 ? DOUBLE_STEP_WEIGHT : STEP_WEIGHT;
            current[cell] += weight;
        }
        sumX[cell] += (x + 0.5) * weight;
        sumY[cell] += (y + 0.5) * weight;
        sumZ[cell] += (z + 0.5) * weight;
        sumWeight[cell] += weight;
        posX[cell] = sumX[cell] / sumWeight[cell];
        posY[cell] = sumY[cell] / sumWeight[cell];
        posZ[cell] = sumZ[cell] / sumWeight[cell];
    }

    /** Forgets cells not seen in this pass or the one before. Call once per tick. */
    public void expire() {
        for (int i = 0; i < MAX_CELLS; i++) {
            if (used[i] && cellPass[i] < pass - 1) used[i] = false;
        }
    }

    /** Forgets all pins; the voices pin their cells again every tick. */
    public void clearPins() {
        for (int i = 0; i < MAX_CELLS; i++) pinned[i] = false;
    }

    /** Protects the cell with this key from eviction until the next {@link #clearPins()}; unknown keys are ignored. */
    public void pin(long id) {
        int cell = find(id);
        if (cell >= 0) pinned[cell] = true;
    }

    public boolean pinned(int cell) { return used[cell] && pinned[cell]; }

    public void reset() {
        for (int i = 0; i < MAX_CELLS; i++) {
            used[i] = false;
            pinned[i] = false;
        }
        pass = 0;
    }

    private int allocate(Kind k, long id, double x, double y, double z) {
        int slot = -1;
        double farthest = distanceSq(x, y, z);
        for (int i = 0; i < MAX_CELLS; i++) {
            if (!used[i]) {
                slot = i;
                break;
            }
        }
        if (slot < 0) {
            // Full: the farthest cell no voice is anchored to gives way, unless the new one is farther still.
            for (int i = 0; i < MAX_CELLS; i++) {
                if (pinned[i]) continue;
                double d = distanceSq(posX[i], posY[i], posZ[i]);
                if (d > farthest) {
                    farthest = d;
                    slot = i;
                }
            }
            if (slot < 0) return -1;
        }
        used[slot] = true;
        pinned[slot] = false;
        kind[slot] = k;
        key[slot] = id;
        cellPass[slot] = pass;
        current[slot] = 0.0;
        previous[slot] = 0.0;
        sumX[slot] = sumY[slot] = sumZ[slot] = sumWeight[slot] = 0.0;
        posX[slot] = x;
        posY[slot] = y;
        posZ[slot] = z;
        return slot;
    }

    private double distanceSq(double x, double y, double z) {
        double dx = x - listenerX;
        double dy = y - listenerY;
        double dz = z - listenerZ;
        return dx * dx + dy * dy + dz * dz;
    }

    /** Index of the cell with this key, or -1. */
    public int find(long id) {
        for (int i = 0; i < MAX_CELLS; i++) {
            if (used[i] && key[i] == id) return i;
        }
        return -1;
    }

    /** Identity of a cell: kind plus cell coordinates, stable across table slots. */
    public static long key(Kind k, int cellX, int cellY, int cellZ) {
        return ((long) (cellX & 0xFFFFFF) << 40) | ((long) (cellZ & 0xFFFFFF) << 16) | ((long) (cellY & 0x7FFF) << 1)
                | k.ordinal();
    }

    public boolean used(int cell) { return used[cell]; }
    public Kind kind(int cell) { return kind[cell]; }
    public long key(int cell) { return key[cell]; }
    /** Weighted centre of the moving water seen in the cell. */
    public double x(int cell) { return posX[cell]; }
    public double y(int cell) { return posY[cell]; }
    public double z(int cell) { return posZ[cell]; }

    public int usedCount() {
        int count = 0;
        for (boolean u : used) if (u) count++;
        return count;
    }

    /** Strength 0..1 of a cell from the better of the current and the previous pass. */
    public double amount(int cell) {
        if (!used[cell]) return 0.0;
        // Seen in this pass: the better of this and the last pass. Last seen in the pass before: that value only.
        double value = cellPass[cell] == pass ? Math.max(current[cell], previous[cell]) : current[cell];
        return kind[cell] == Kind.RUSH ? rushAmount(value) : babbleAmount(value);
    }

    /** Babble strength from the summed column weight: square root (perceived loudness grows slowly), capped at 1. */
    public static double babbleAmount(double weight) {
        if (!(weight > 0)) return 0.0;
        return Math.sqrt(Math.min(1.0, weight / BABBLE_FULL_WEIGHT));
    }

    /** Rush strength from the fall height: 0 below {@link #RUSH_MIN_CELLS}, 0.3 there, 1 from {@link #RUSH_FULL_CELLS}. */
    public static double rushAmount(double fall) {
        if (!(fall >= RUSH_MIN_CELLS)) return 0.0;
        double t = (fall - RUSH_MIN_CELLS) / (double) (RUSH_FULL_CELLS - RUSH_MIN_CELLS);
        return 0.3 + 0.7 * Math.min(1.0, t);
    }

    /** Linear distance gain matching the engine's linear attenuation over {@code range}; 0 at or beyond it. */
    public static double distanceGain(double distance, int range) {
        if (!(distance >= 0)) return 0.0;
        return Math.max(0.0, 1.0 - distance / range);
    }
}
