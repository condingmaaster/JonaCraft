package io.github.codingjona.jonacraft.wildlife;

/** Dimension-local block coordinate of a perceived or remembered target. */
public record Spot(int x, int y, int z) {
    public float distanceTo(int px, int py, int pz) {
        double dx = (double) x - px, dy = (double) y - py, dz = (double) z - pz;
        return (float) StrictMath.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
