package io.github.codingjona.jonacraft.wildlife;

/**
 * Injected plain perception data; the decision logic never queries a world. Null spot = nothing visible.
 *
 * <p>{@code socialDrink}: a herd member nearby is drinking (the herd follows a thirsty lead to water).
 * {@code sleepDrive}: the daily rhythm's wish to sleep now, 0..1 ({@link RhythmLogic}). {@code sentinel}: this animal
 * keeps watch for its herd and must not lie down.
 */
public record PerceptionSnapshot(int x, int y, int z, float threatLevel, Spot food, Spot water, boolean safeRestSpot,
                                 boolean socialDrink, float sleepDrive, boolean sentinel) {
    public PerceptionSnapshot {
        threatLevel = Needs.unit(threatLevel);
        sleepDrive = Needs.unit(sleepDrive);
    }

    public PerceptionSnapshot(int x, int y, int z, float threatLevel, Spot food, Spot water, boolean safeRestSpot) {
        this(x, y, z, threatLevel, food, water, safeRestSpot, false, 0f, false);
    }

    public static PerceptionSnapshot empty(int x, int y, int z) {
        return new PerceptionSnapshot(x, y, z, 0f, null, null, false);
    }
}
