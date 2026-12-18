package io.github.codingjona.jonacraft.wildlife;

/** Pure herd cohesion arithmetic: where the nearby herd is and whether an individual has strayed from it. */
public final class HerdLogic {
    /** Most herd members considered per decision; the adapter never passes more. */
    public static final int MAX_NEIGHBOURS = 4;

    private HerdLogic() {}

    /** Horizontal centroid {x, z} of the first {@code count} members (at most MAX_NEIGHBOURS); null when empty. */
    public static double[] centroid(double[] xs, double[] zs, int count) {
        int n = Math.max(0, Math.min(Math.min(count, MAX_NEIGHBOURS), Math.min(xs.length, zs.length)));
        if (n == 0) return null;
        double x = 0, z = 0;
        for (int i = 0; i < n; i++) {
            x += xs[i];
            z += zs[i];
        }
        return new double[] {x / n, z / n};
    }

    /**
     * True when a calm animal should walk back to the herd: there is a herd, and it is farther than the cohesion
     * radius. Sociable individuals (0..1) keep closer; the radius shrinks by up to a third.
     */
    public static boolean shouldRegroup(double dx, double dz, double radius, float sociability, int neighbours) {
        if (neighbours <= 0 || !(radius > 0)) return false;
        double keep = radius * (1.0 - Needs.unit(sociability) / 3.0);
        return dx * dx + dz * dz > keep * keep;
    }
}
