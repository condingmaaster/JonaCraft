package io.github.codingjona.jonacraft.industry.logic;

/**
 * How much shaft power each processing machine needs before it turns at all. Pure constants, shared by the
 * machines and the self-test.
 *
 * <p>Hand mill and saw bench take any power and can be cranked by hand. The screw press cannot be cranked
 * and ignores power below {@link #SCREW_PRESS_MIN}: 8 units per tick are two rotation units, the speed at
 * which the mill grinds twice as fast. One water wheel delivers 4 (one flowing position), 6, 8 or 10 (four),
 * so a press needs a wheel with at least three flowing positions to itself, or two wheels. Sharing one
 * wheel with another machine through a gearbox halves its share and stops the press: how the line is laid
 * out decides whether the press runs.
 */
public final class MachinePower {
    public static final int HAND_MILL_MIN = 0;
    public static final int SAW_BENCH_MIN = 0;
    public static final int SCREW_PRESS_MIN = 2 * RotationIntake.POWER_PER_ROTATION;

    private MachinePower() {}
}
