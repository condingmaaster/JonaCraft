package io.github.codingjona.jonacraft.combat.logic;

/**
 * Angle curves of the visible mob reactions, in degrees. The client mixin on
 * {@code LivingEntityRenderer.setupRotations} turns them into pose-stack rotations around the mob's feet: the
 * knockdown lays the model down backwards (ease in, hold, ease out, so it gets up again) and stumble/stun add a
 * short sway. The hitbox is untouched. Pure, so the self-test checks continuity and bounds.
 */
public final class ReactionPose {
    private ReactionPose() {}

    /** How far the model tilts when it lies down (not exactly 90: the feet stay in contact, the head does not clip). */
    public static final float DOWN_DEGREES = 85f;
    /** Ticks to go down and to get up (shortened for very short reactions, see {@link #knockdownAngle}). */
    public static final int EASE_IN = 4;
    public static final int EASE_OUT = 6;

    private static float smooth(float u) {
        float c = Math.max(0f, Math.min(1f, u));
        return c * c * (3f - 2f * c);
    }

    /** Backwards tilt in [0, {@link #DOWN_DEGREES}] {@code elapsed} ticks into a knockdown of {@code total} ticks. */
    public static float knockdownAngle(float elapsed, int total) {
        if (total <= 0 || elapsed <= 0f || elapsed >= total) {
            return 0f;
        }
        float in = Math.min(EASE_IN, total / 3f);
        float out = Math.min(EASE_OUT, total / 3f);
        if (elapsed < in) {
            return DOWN_DEGREES * smooth(elapsed / in);
        }
        if (elapsed > total - out) {
            return DOWN_DEGREES * smooth((total - elapsed) / out);
        }
        return DOWN_DEGREES;
    }

    /** Sideways sway (roll) of a stumbling (decaying, wide) or stunned (steady, small) mob; 0 for other kinds. */
    public static float swayRoll(Reaction r, float elapsed, int total) {
        if (total <= 0 || elapsed < 0f || elapsed >= total) {
            return 0f;
        }
        return switch (r) {
            case STUMBLE -> 7f * (1f - elapsed / total) * (float) Math.sin(elapsed * 0.85);
            case STUN -> 4f * Math.min(1f, (total - elapsed) / 3f) * (float) Math.sin(elapsed * 0.55);
            default -> 0f;
        };
    }
}
