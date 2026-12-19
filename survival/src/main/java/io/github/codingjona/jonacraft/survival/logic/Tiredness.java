package io.github.codingjona.jonacraft.survival.logic;

/** Rest (docs/design/SURVIVAL.md section 2.4). Tiredness never hurts; it only modifies stamina and mining. */
public final class Tiredness {
    private Tiredness() {}

    public static final float MAX = 100f;
    public static final float TIRED = 60f;
    public static final float EXHAUSTED = 85f;
    public static final float EXHAUSTION_PER_POINT = 4f;
    /** Sitting removes one point per 40 ticks, twice as fast next to a lit campfire. */
    public static final int SIT_TICKS_PER_POINT = 40;

    public static float step(float tiredness, int ticks, float exhaustion, boolean sitting, boolean nearCampfire,
                             int awakeTicksPerPoint) {
        float t = Float.isFinite(tiredness) ? tiredness : 0f;
        if (sitting) {
            t -= ticks / (float) SIT_TICKS_PER_POINT * (nearCampfire ? 2f : 1f);
        } else {
            t += ticks / (float) Math.max(1, awakeTicksPerPoint);
        }
        t += Math.max(0f, exhaustion) / EXHAUSTION_PER_POINT;
        return clamp(t);
    }

    public static float clamp(float t) {
        if (!Float.isFinite(t)) {
            return 0f;
        }
        return Math.max(0f, Math.min(MAX, t));
    }

    /** Stamina regeneration factor from tiredness alone. */
    public static float regenFactor(float t) {
        return t >= TIRED ? 0.8f : 1f;
    }

    public static float maxFactor(float t) {
        return t >= EXHAUSTED ? 0.8f : 1f;
    }
}
