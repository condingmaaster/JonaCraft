package io.github.codingjona.jonacraft.industry.logic;

/**
 * How much shaft power each processing machine needs before it turns at all. Pure constants, shared by the
 * machines and the self-test.
 *
 * <p>Hand mill and saw bench take any power and can be cranked by hand. The screw press cannot be cranked
 * and ignores power below {@link #SCREW_PRESS_MIN}: 6 units per tick, where it runs at its slow speed (one
 * work step per tick). From {@link #SCREW_PRESS_NORMAL} (8, two rotation units) it runs at its normal speed,
 * 16 and above is the fast speed. One water wheel delivers 4 (one flowing position), 6, 8 or 10 (four), so a
 * press needs a wheel with at least two flowing positions to itself (three for normal speed), or two wheels.
 * Sharing one wheel with another machine through a gearbox halves its share: how the line is laid out
 * decides whether the press runs.
 */
public final class MachinePower {
    public static final int HAND_MILL_MIN = 0;
    public static final int SAW_BENCH_MIN = 0;
    /** The least power at which the press turns at all (slow speed). */
    public static final int SCREW_PRESS_MIN = 6;
    /** The power from which the press runs at its normal speed: two rotation units. */
    public static final int SCREW_PRESS_NORMAL = 2 * RotationIntake.POWER_PER_ROTATION;

    private MachinePower() {}
}
