package io.github.codingjona.jonacraft.building.logic;

/**
 * Dependency-free analysis of the surface an object would rest on.
 *
 * <p>Boxes are {@code {minX, minY, minZ, maxX, maxY, maxZ}} in block units (the supporting block's outline shape,
 * 0..1, y may exceed 1). The footprint is {@code {minX, minZ, maxX, maxZ}} of the object. The footprint is sampled
 * on a 1/16 grid (pixel centres). For every sample the "column top" is the highest box top above it. The object rests
 * on the highest column top under its footprint ({@link Result#height}); {@link Result#coverage} is the fraction of
 * samples whose column reaches that height, i.e. how much of the footprint actually touches the surface.
 */
public final class SupportMath {
    private static final double EPS = 1.0E-6;
    private static final int GRID = 16;

    private SupportMath() {
    }

    /** Height the object would rest on (0 = nothing under it) and the touching fraction of its footprint. */
    public record Result(double height, double coverage) {
        /** Supported when there is a surface no higher than the block boundary that covers enough of the footprint. */
        public boolean supported(double minCoverage) {
            return height > EPS && height <= 1.0 + EPS && coverage + EPS >= minCoverage;
        }

        /** Downward shift (≤ 0) that seats the object on a surface below the block boundary. */
        public double seatOffset() {
            return height < 1.0 - EPS ? height - 1.0 : 0.0;
        }
    }

    public static Result analyse(double[][] boxes, double[] footprint) {
        int x0 = (int) Math.floor(footprint[0] * GRID + EPS);
        int z0 = (int) Math.floor(footprint[1] * GRID + EPS);
        int x1 = (int) Math.ceil(footprint[2] * GRID - EPS);
        int z1 = (int) Math.ceil(footprint[3] * GRID - EPS);
        int n = Math.max(0, x1 - x0) * Math.max(0, z1 - z0);
        if (n == 0) {
            return new Result(0, 0);
        }
        double[] tops = new double[n];
        double height = 0;
        int i = 0;
        for (int x = x0; x < x1; x++) {
            for (int z = z0; z < z1; z++) {
                double sx = (x + 0.5) / GRID;
                double sz = (z + 0.5) / GRID;
                double top = 0;
                for (double[] b : boxes) {
                    if (sx > b[0] && sx < b[3] && sz > b[2] && sz < b[5]) {
                        top = Math.max(top, b[4]);
                    }
                }
                tops[i++] = top;
                height = Math.max(height, top);
            }
        }
        if (height <= EPS) {
            return new Result(0, 0);
        }
        int touching = 0;
        for (double top : tops) {
            if (top >= height - EPS) {
                touching++;
            }
        }
        return new Result(height, (double) touching / n);
    }

    /** Pixel boxes (0..16) to block units, for tests and readable constants. */
    public static double[][] px(double[][] pixels) {
        double[][] out = new double[pixels.length][6];
        for (int i = 0; i < pixels.length; i++) {
            for (int k = 0; k < 6; k++) {
                out[i][k] = pixels[i][k] / 16.0;
            }
        }
        return out;
    }
}
