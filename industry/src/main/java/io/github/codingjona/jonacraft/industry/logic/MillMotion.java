package io.github.codingjona.jonacraft.industry.logic;

/**
 * Visual motion of the mill's rotor (upper millstone and crank). Pure arithmetic, no Minecraft types.
 *
 * <p>The server only tells the client the stored rotation and whether the mill is working, and only when
 * that changes meaningfully. From there the client predicts the drain of the stored rotation exactly like
 * {@link MillState#tick} (one unit per working tick, {@link MillState#IDLE_DECAY} per idle tick) and
 * integrates an angle from an eased angular speed. {@link #sync} never touches angle or speed, so an
 * arriving update cannot make the rotor jump.
 *
 * <p>Invariants: the angle is within [0, 360); the speed is within [0, {@link #TURN_SPEED}]; all values are
 * finite; a motion at rest stays bit-identical under further steps. Single-threaded.
 */
public final class MillMotion {
    /** Degrees per tick while rotation is stored: two thirds of a revolution per second. */
    public static final float TURN_SPEED = 12.0f;
    /** Fraction of the missing speed gained per tick after a crank. */
    public static final float SPIN_UP = 0.35f;
    /** Fraction of the speed lost per tick once the stored rotation has run out. */
    public static final float SPIN_DOWN = 0.12f;
    /** Smallest speed loss per tick while spinning down, so the rotor does not creep for seconds. */
    public static final float MIN_BRAKE = 0.15f;
    /** Upper bound of ticks integrated by one {@link #advance}; longer than any possible run-out. */
    public static final int MAX_CATCH_UP = 240;

    private static final long UNSET = Long.MIN_VALUE;

    private int rotation;
    private boolean working;
    /** A shaft keeps the mill turning: the stored rotation is held instead of predicted to drain. */
    private boolean driven;
    private float speed;
    private float angle;
    /** Angle added by the last step; used to interpolate between ticks. */
    private float delta;
    private long tick = UNSET;

    private float aimedAngle = Float.NaN;
    private float sin;
    private float cos = 1.0f;

    public int rotation() { return rotation; }
    public boolean working() { return working; }
    public float speed() { return speed; }
    /** Angle in degrees at the end of the last integrated tick, within [0, 360). */
    public float angle() { return angle; }

    /** True when nothing moves and nothing is stored: steps are no-ops. */
    public boolean atRest() { return rotation <= 0 && speed == 0.0f && !driven; }

    public boolean driven() { return driven; }

    /** Whether a shaft currently turns the mill. Like {@link #sync}, this never touches angle or speed. */
    public void setDriven(boolean isDriven) { driven = isDriven; }

    /** Takes over the server's values. Angle and speed are kept, so the rotor never jumps. */
    public void sync(int storedRotation, boolean isWorking) {
        rotation = Math.max(0, Math.min(MillState.MAX_ROTATION, storedRotation));
        working = isWorking && rotation > 0;
    }

    /** As {@link #sync}, after playing the old values out up to {@code gameTick}. */
    public void syncAt(long gameTick, int storedRotation, boolean isWorking) {
        advance(gameTick);
        sync(storedRotation, isWorking);
    }

    /** One game tick. Deterministic; returns immediately while at rest. */
    public void step() {
        if (atRest()) {
            delta = 0.0f;
            return;
        }
        if (rotation > 0 || driven) {
            if (!driven) {
                rotation = Math.max(0, rotation - (working ? 1 : MillState.IDLE_DECAY));
                if (rotation == 0) working = false;
            }
            speed += (TURN_SPEED - speed) * SPIN_UP;
            if (speed > TURN_SPEED) speed = TURN_SPEED;
        } else {
            speed -= Math.max(speed * SPIN_DOWN, MIN_BRAKE);
            if (speed < MIN_BRAKE) speed = 0.0f;
        }
        delta = speed;
        angle = wrap(angle + speed);
    }

    /**
     * Integrates whole ticks up to {@code gameTick}. The first call only records the time. A clock that
     * stands still or runs backwards integrates nothing; a long gap is bounded by {@link #MAX_CATCH_UP},
     * which is more than a full run-out, so the result is still exact.
     */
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

    /**
     * Prepares {@link #sin()} and {@link #cos()} for {@link #angle(float)}. The trigonometry is skipped
     * while the angle is unchanged, which is every frame of a mill at rest.
     */
    public void aim(float partialTick) {
        float aimed = angle(partialTick);
        if (aimed == aimedAngle) return;
        aimedAngle = aimed;
        double radians = Math.toRadians(aimed);
        sin = (float) Math.sin(radians);
        cos = (float) Math.cos(radians);
    }

    public float sin() { return sin; }
    public float cos() { return cos; }

    private static float wrap(float degrees) {
        float wrapped = degrees % 360.0f;
        if (wrapped < 0.0f) wrapped += 360.0f;
        return wrapped >= 360.0f ? 0.0f : wrapped;
    }
}
