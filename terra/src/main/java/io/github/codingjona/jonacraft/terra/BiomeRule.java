package io.github.codingjona.jonacraft.terra;

import java.util.Objects;

/**
 * Climate and elevation suitability for one candidate biome.
 * Pure data: a rule never touches the world. Ranges are tuning hypotheses.
 *
 * @param id             namespaced biome id, e.g. {@code jonacraft_terra:maple_wood}
 * @param minSurface     lowest surface Y (inclusive) where the biome may appear
 * @param maxSurface     highest surface Y (inclusive) where the biome may appear
 * @param temperature    preferred temperature in [0, 1]
 * @param moisture       preferred moisture in [0, 1]
 * @param tolerance      climate radius in [0.05, 1]; larger means broader coverage
 */
public record BiomeRule(String id, int minSurface, int maxSurface,
                        double temperature, double moisture, double tolerance) {
    public BiomeRule {
        Objects.requireNonNull(id);
        if (!id.matches("[a-z0-9_.-]{1,64}:[a-z0-9_./-]{1,64}"))
            throw new IllegalArgumentException("Invalid biome id: " + id);
        if (minSurface > maxSurface
                || minSurface < TerrainPreview.MIN_SURFACE || maxSurface > TerrainPreview.MAX_SURFACE)
            throw new IllegalArgumentException("Invalid surface range for " + id);
        if (!unit(temperature) || !unit(moisture))
            throw new IllegalArgumentException("Climate preference outside [0, 1] for " + id);
        if (!(tolerance >= 0.05 && tolerance <= 1))
            throw new IllegalArgumentException("Invalid tolerance for " + id);
    }

    boolean allows(int surface) {
        return surface >= minSurface && surface <= maxSurface;
    }

    /** Lower is better; 0 at the preferred climate. */
    double score(double sampleTemperature, double sampleMoisture) {
        double dt = (sampleTemperature - temperature) / tolerance;
        double dm = (sampleMoisture - moisture) / tolerance;
        return dt * dt + dm * dm;
    }

    private static boolean unit(double value) {
        return value >= 0 && value <= 1;
    }
}
