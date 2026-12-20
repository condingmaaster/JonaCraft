package io.github.codingjona.jonacraft.industry.logic;

/**
 * The turntable effect of a running hand mill: what stands on top of it is carried round the vertical axis of
 * the block. Pure arithmetic, no Minecraft types; the world side is {@code Turntable} (server, mobs and
 * items) and the client tick (the local player).
 *
 * <p>Rate: one turn in {@link #TURN_TICKS} ticks (4 s) at speed step 1, twice that at step 2, and no faster
 * from step 3 on ({@link #MAX_STEP}): a full turn takes 2 s at most. The direction is that of the drawn
 * rotor, clockwise seen from above; {@code yaw} grows clockwise in the game, so the carried body's yaw
 * increases by the same angle.
 *
 * <p>Who is carried ({@link #eligible}): something that stands on the surface ({@link #onTop}: its feet
 * between the top of the stone and the top of the hopper, a tolerance of {@link #BAND_TOLERANCE} each way)
 * within {@link #RADIUS} of the axis, on the ground, not riding, not sneaking, not flying, not a spectator.
 * Anything outside the radius is not carried. Carrying never changes the height and never damages or pushes.
 */
public final class TurntableRule {
    /** Ticks for one full turn at speed step 1. */
    public static final int TURN_TICKS = 80;
    /** The highest speed step that still makes the carry faster; steps above it carry as fast as this one. */
    public static final int MAX_STEP = 2;
    /** Radius of the turning stone in blocks: half of its 12-pixel width. */
    public static final double RADIUS = 6.0 / 16.0;
    /** Height of the stone's top surface above the block's floor, and of the hopper's top. */
    public static final double STONE_TOP = 11.0 / 16.0;
    public static final double HOPPER_TOP = 1.0;
    /** How far above or below those two surfaces a pair of feet still counts as standing on the mill. */
    public static final double BAND_TOLERANCE = 0.1;
    /** Most entities one mill carries in a tick; the rest simply stand still. */
    public static final int MAX_CARRIED = 16;

    /** The new horizontal position and yaw after one carry step. */
    public record Carry(double x, double z, float yaw) {}

    /** Degrees per tick at a speed step: 0 when the mill does not turn, then 4.5 per step up to {@link #MAX_STEP}. */
    public static double degreesPerTick(int speedStep) {
        if (speedStep <= 0) return 0.0;
        return 360.0 / TURN_TICKS * Math.min(speedStep, MAX_STEP);
    }

    /** Ticks one full turn takes at a speed step; 0 when the mill does not turn. */
    public static int ticksPerTurn(int speedStep) {
        return speedStep <= 0 ? 0 : TURN_TICKS / Math.min(speedStep, MAX_STEP);
    }

    /** Fewest ticks between two block updates for a change between the two turning speeds (1 and 2). */
    public static final int SYNC_INTERVAL = 10;

    /**
     * The speed step clients are told: the raw step capped at {@link #MAX_STEP}, because nothing turns faster
     * than that, so a shaft whose power wobbles between 4 and 8 sends nothing.
     */
    public static int shownStep(int rawStep) {
        return Math.max(0, Math.min(MAX_STEP, rawStep));
    }

    /**
     * Whether a change of the shown step is sent now: starting or stopping at once, a change between the
     * turning speeds at most once per {@link #SYNC_INTERVAL} ticks (power that fluctuates every tick sends at
     * most one block update per interval); an unchanged step never.
     */
    public static boolean syncNow(int shown, int sent, long ticksSinceLastSync) {
        if (shown == sent) return false;
        if (shown == 0 || sent == 0) return true;
        return ticksSinceLastSync >= SYNC_INTERVAL;
    }

    /** Whether feet at this height above the block's floor stand on the stone or the hopper. */
    public static boolean onTop(double feetAboveFloor) {
        return feetAboveFloor >= STONE_TOP - BAND_TOLERANCE && feetAboveFloor <= HOPPER_TOP + BAND_TOLERANCE;
    }

    /** The conditions that keep something from being carried; see the class comment. */
    public static boolean eligible(boolean onGround, boolean riding, boolean sneaking, boolean flying, boolean spectator) {
        return onGround && !riding && !sneaking && !flying && !spectator;
    }

    /**
     * Where something at {@code (x, z)} stands after the stone turned by {@code degrees} about
     * {@code (axisX, axisZ)}, and its yaw {@code yaw} then; null when it lies outside the stone's radius, when
     * the angle is not a positive finite number or when any coordinate is not finite. Keeps the distance to
     * the axis, so it can never drift outwards.
     */
    public static Carry carry(double axisX, double axisZ, double x, double z, float yaw, double degrees) {
        if (!(degrees > 0.0) || Double.isInfinite(degrees) || !Double.isFinite(axisX + axisZ + x + z) || !Float.isFinite(yaw)) {
            return null;
        }
        double dx = x - axisX;
        double dz = z - axisZ;
        if (dx * dx + dz * dz > RADIUS * RADIUS) return null;
        double angle = Math.toRadians(degrees);
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        return new Carry(axisX + dx * cos - dz * sin, axisZ + dx * sin + dz * cos, yaw + (float) degrees);
    }

    private TurntableRule() {}
}
