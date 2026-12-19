package io.github.codingjona.jonacraft.wildlife;

/**
 * Pure decisions for the careful enderman layer: a calm enderman (no target) that hears a noise turns towards it,
 * drifts slowly closer but stops at a stand-off distance, and lingers there looking at the place before vanilla
 * wandering resumes. It never walks right up to the source (a player who hears it coming must not be forced to
 * look at it), and sound never makes it hostile. Stare, teleport, block carrying, water and daylight behaviour stay
 * vanilla. No Minecraft types.
 */
public final class EndermanLogic {
    public enum Step { IDLE, TURN, DRIFT, STOP, LINGER }

    /** Never closer to the noise than this. */
    public static final double STANDOFF = 6.0;
    /** Ticks it stands looking at the place after stopping. */
    public static final int LINGER_TICKS = 60;
    /** Slow, careful walk (multiple of the movement attribute). */
    public static final double DRIFT_SPEED = 0.7;
    /** Endermen only take up noises at least this loud (more aloof than monsters). */
    public static final float MIN_LOUDNESS = 0.25f;

    private EndermanLogic() {}

    /**
     * Step for the current hearing phase. STOP means: give up following now and start lingering (the adapter then
     * stops the hearing state and sets {@code lingerUntil}).
     */
    public static Step step(MonsterLogic.Hearing.Phase phase, double distanceToNoise, long now, long lingerUntil) {
        if (lingerUntil != Long.MIN_VALUE && now < lingerUntil) return Step.LINGER;
        if (phase == null || phase == MonsterLogic.Hearing.Phase.IDLE) return Step.IDLE;
        if (phase == MonsterLogic.Hearing.Phase.TURN) return Step.TURN;
        return distanceToNoise <= STANDOFF ? Step.STOP : Step.DRIFT;
    }

    /** Whether a noise is loud enough at the enderman (walls already counted) to be taken up at all. */
    public static boolean interested(float loudness) {
        return loudness >= MIN_LOUDNESS;
    }
}
