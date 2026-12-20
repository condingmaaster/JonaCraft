package io.github.codingjona.jonacraft.industry.logic;

/**
 * Visual motion of a part that turns at a speed following the power it carries (shaft, water wheel).
 * Pure arithmetic, no Minecraft types. The server only sends the power when it changes; the client eases
 * its angular speed towards the matching target and integrates an angle, so an update never makes the
 * part jump.
 *
 * <p>Invariants: the angle is within [0, 360); the speed is within [0, {@link #MAX_SPEED}]; all values
 * are finite; a motion at rest stays bit-identical under further steps. Single-threaded.
 */
public final class SpinMotion {
    /** Fastest turn in degrees per tick. */
    public static final float MAX_SPEED = 18.0f;
    /** Slowest powered turn in degrees per tick. */
    public static final float BASE_SPEED = 5.0f;
    /** Fraction of the speed difference closed per tick. */
    public static final float EASE = 0.12f;
    /** Smallest speed change per tick, so the part does not creep towards its target for seconds. */
    public static final float MIN_CHANGE = 0.1f;
    /** Upper bound of ticks integrated by one {@link #advance}. */
    public static final int MAX_CATCH_UP = 200;

    private static final long UNSET = Long.MIN_VALUE;

    /** Factor on the speed: below 1 for large parts that turn slower than the shaft driving them. */
    private final float gear;
    private float target;
    private float speed;
    private float angle;
    private float delta;
    private long tick = UNSET;

    public SpinMotion() { this(1.0f); }

    public SpinMotion(float gear) {
        this.gear = gear > 0.0f && gear <= 1.0f ? gear : 1.0f;   // also catches NaN
    }

    /** Degrees per tick for a power level: 0 at rest, rising with the power up to {@link #MAX_SPEED}. */
    public static float speedFor(int power) {
        if (power <= 0) return 0.0f;
        return Math.min(MAX_SPEED, BASE_SPEED + 0.5f * power);
    }

    /**
     * Degrees per tick for a power level at a gear stage ({@link GearStage}): halved per reduction and doubled
     * per gear the other way, never above {@link #MAX_SPEED}.
     */
    public static float speedFor(int power, int stage) {
        return Math.min(MAX_SPEED, speedFor(power) * GearStage.spinScale(stage));
    }

    public void setPower(int power) { target = speedFor(power) * gear; }

    /** As {@link #setPower(int)}, for a part behind gears: it turns at the speed its stage gives. */
    public void setPower(int power, int stage) { target = speedFor(power, stage) * gear; }

    public float target() { return target; }
    public float speed() { return speed; }
    public float angle() { return angle; }
    public boolean atRest() { return target == 0.0f && speed == 0.0f; }

    /** One game tick. Deterministic; a no-op at rest. */
    public void step() {
        if (atRest()) {
            delta = 0.0f;
            return;
        }
        float missing = target - speed;
        float change = Math.max(Math.abs(missing) * EASE, MIN_CHANGE);
        if (change >= Math.abs(missing)) speed = target;
        else speed += missing > 0 ? change : -change;
        delta = speed;
        angle = wrap(angle + speed);
    }

    /** Integrates whole ticks up to {@code gameTick}; the first call only records the time. */
    public void advance(long gameTick) {
        if (tick == UNSET) {
            tick = gameTick;
            return;
        }
        long steps = gameTick - tick;
        tick = gameTick;
        if (steps <= 0) return;
        if (steps > MAX_CATCH_UP) steps = MAX_CATCH_UP;
        for (long i = 0; i < steps; i++) {
            step();
            if (atRest() && delta == 0.0f) return;
        }
    }

    /** Angle in degrees within [0, 360), {@code partialTick} (0..1) of the way through the last step. */
    public float angle(float partialTick) {
        if (delta == 0.0f) return angle;
        float partial = partialTick >= 0.0f && partialTick <= 1.0f ? partialTick : 1.0f; // also catches NaN
        return wrap(angle - delta * (1.0f - partial));
    }

    private static float wrap(float degrees) {
        float wrapped = degrees % 360.0f;
        if (wrapped < 0.0f) wrapped += 360.0f;
        return wrapped >= 360.0f ? 0.0f : wrapped;
    }
}
