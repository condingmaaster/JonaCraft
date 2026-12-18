package io.github.codingjona.jonacraft.industry.logic;

/**
 * How much rotation a water wheel makes. Pure arithmetic, no Minecraft types.
 *
 * <p>The wheel looks at the eight positions around it in its own plane (above, below, both sides and the
 * four diagonals), where its rim and paddles are. Flowing water there pushes the paddles; still water
 * (source blocks) does not. Anything solid in one of the eight positions jams the wheel.
 */
public final class WaterWheelRule {
    /** Positions around the wheel that are checked. */
    public static final int POSITIONS = 8;
    /** Power from the first position with flowing water: enough for one machine at normal speed. */
    public static final int BASE_POWER = RotationIntake.POWER_PER_ROTATION;
    /** Power added by each further position with flowing water. */
    public static final int POWER_PER_SIDE = 2;
    /** Positions beyond this number add nothing. */
    public static final int MAX_SIDES = 4;
    public static final int MAX_POWER = BASE_POWER + (MAX_SIDES - 1) * POWER_PER_SIDE;

    /** Power units per tick for a number of positions with flowing water; none when jammed. */
    public static int power(int flowingSides, boolean blocked) {
        if (blocked || flowingSides <= 0) return 0;
        return BASE_POWER + (Math.min(flowingSides, MAX_SIDES) - 1) * POWER_PER_SIDE;
    }

    private WaterWheelRule() {}
}
