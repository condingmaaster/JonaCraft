package io.github.codingjona.jonacraft.atmosphere.logic;

/**
 * A level that follows a target smoothly: one-pole smoothing ({@code follow} of the gap per tick) with a cap on
 * how far it may move per tick, so a jumping target never produces an audible step. Below {@link #SILENCE}
 * with a silent target it snaps to exactly 0, so the client can let go of its sound instance.
 */
public final class SmoothLevel {
    public static final double SILENCE = 0.002;

    private final double follow;
    private final double maxRise;
    private final double maxFall;
    private double level;

    public SmoothLevel(double follow, double maxRise, double maxFall) {
        if (!(follow > 0 && follow <= 1 && maxRise > 0 && maxFall > 0)) throw new IllegalArgumentException("rates");
        this.follow = follow;
        this.maxRise = maxRise;
        this.maxFall = maxFall;
    }

    /** One tick towards {@code target} (clamped to 0..1); returns the new level. */
    public double step(double target) {
        double goal = Double.isNaN(target) ? 0.0 : Math.max(0.0, Math.min(1.0, target));
        double delta = (goal - level) * follow;
        if (goal > level) delta = Math.max(delta, Math.min(goal - level, SILENCE));   // never stalls just below a goal
        level += Math.max(-maxFall, Math.min(maxRise, delta));
        if (level < SILENCE && goal < SILENCE) level = 0.0;
        return level;
    }

    public double level() {
        return level;
    }

    public void reset() {
        level = 0.0;
    }
}
