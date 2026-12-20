package io.github.codingjona.jonacraft.industry.logic;

/**
 * How much rotation a water wheel makes. Pure arithmetic, no Minecraft types.
 *
 * <p>The wheel counts positions with flowing water: the twelve positions straight out from its body
 * (see {@link WheelGeometry#ring()}), or, for a hub without a body, the eight positions around the hub.
 * Flowing water there pushes the paddles; still water (source blocks) does not. A hub without a body is
 * jammed by anything solid in one of its eight positions.
 */
public final class WaterWheelRule {
    /** Most positions that are ever counted: the ring around a wheel with a body. */
    public static final int POSITIONS = 12;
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
