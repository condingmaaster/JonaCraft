package io.github.codingjona.jonacraft.industry.logic;

/** Timing and reach of the mechanical harvester. Pure arithmetic. */
public final class HarvestRule {
    /** Rotation power needed to run at all. */
    public static final int MIN_POWER = 4;
    /** Ticks between two cycles at the minimum power; every further 4 power halves it, down to {@link #MIN_PERIOD}. */
    public static final int SLOW_PERIOD = 80;
    public static final int MIN_PERIOD = 20;
    /** Crops one cycle may harvest. */
    public static final int PER_CYCLE = 3;
    /** The harvested square is {@code 2 * RADIUS + 1} wide, centred this many blocks in front of the machine. */
    public static final int RADIUS = 2;
    public static final int REACH = 3;

    private HarvestRule() {}

    /** Ticks between cycles for this power, 0 when the machine does not run. */
    public static int period(int power) {
        if (power < MIN_POWER) return 0;
        int period = SLOW_PERIOD;
        for (int step = MIN_POWER * 2; step <= power && period > MIN_PERIOD; step *= 2) period /= 2;
        return Math.max(MIN_PERIOD, period);
    }

    /** Offsets (right, ahead) of the cells scanned, nearest the machine first, 25 of them. */
    public static int[][] cells() {
        int side = 2 * RADIUS + 1;
        int[][] cells = new int[side * side][];
        int n = 0;
        for (int ahead = REACH - RADIUS; ahead <= REACH + RADIUS; ahead++) {
            for (int right = -RADIUS; right <= RADIUS; right++) cells[n++] = new int[] {right, ahead};
        }
        return cells;
    }
}
