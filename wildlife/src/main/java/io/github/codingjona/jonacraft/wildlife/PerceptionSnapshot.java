package io.github.codingjona.jonacraft.wildlife;

/** Injected plain perception data; the decision logic never queries a world. Null spot = nothing visible. */
public record PerceptionSnapshot(int x, int y, int z, float threatLevel, Spot food, Spot water, boolean safeRestSpot) {
    public PerceptionSnapshot {
        threatLevel = Needs.unit(threatLevel);
    }

    public static PerceptionSnapshot empty(int x, int y, int z) {
        return new PerceptionSnapshot(x, y, z, 0f, null, null, false);
    }
}
