package io.github.codingjona.jonacraft.atmosphere.logic;

/**
 * Per-tick work cap of a world scan: at most {@code maxColumns} columns and at most {@code maxLookups} block or
 * heightmap reads. A column is only started when its worst case still fits, so the read cap holds without
 * cutting a column in half. Pure bookkeeping, no allocation.
 */
public final class ScanBudget {
    private final int maxColumns;
    private final int maxLookups;
    private final int worstColumnLookups;
    private int columns;
    private int lookups;

    public ScanBudget(int maxColumns, int maxLookups, int worstColumnLookups) {
        if (maxColumns < 1 || worstColumnLookups < 1 || worstColumnLookups > maxLookups) {
            throw new IllegalArgumentException("budget");
        }
        this.maxColumns = maxColumns;
        this.maxLookups = maxLookups;
        this.worstColumnLookups = worstColumnLookups;
    }

    /** Starts a new tick. */
    public void begin() {
        columns = 0;
        lookups = 0;
    }

    /** True, and counts the column, when one more column fits this tick even in its worst case. */
    public boolean startColumn() {
        if (columns >= maxColumns || lookups + worstColumnLookups > maxLookups) return false;
        columns++;
        return true;
    }

    /** Counts one read; false (and nothing counted) when the tick's read cap is already reached. */
    public boolean lookup() {
        if (lookups >= maxLookups) return false;
        lookups++;
        return true;
    }

    public int columns() {
        return columns;
    }

    public int lookups() {
        return lookups;
    }

    public int maxColumns() {
        return maxColumns;
    }

    public int maxLookups() {
        return maxLookups;
    }
}
