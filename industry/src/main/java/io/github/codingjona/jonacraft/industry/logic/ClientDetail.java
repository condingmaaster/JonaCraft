package io.github.codingjona.jonacraft.industry.logic;

import io.github.codingjona.jonacraft.core.PerformanceProfile;

import java.util.Map;

/**
 * Client-side draw caps of the industry blocks (docs/design/PERFORMANCE.md). Each value comes from the performance
 * profile unless {@code config/jonacraft_industry.properties} sets it explicitly; an explicit value always wins.
 * Nothing here touches the server simulation: power, belts and machines run the same in every profile.
 *
 * @param itemDistance  blocks up to which items riding on belts are drawn
 * @param partDistance  blocks up to which turning parts (mill, saw, press, shaft, gauge, gearbox) are drawn; the
 *                      water wheel, three blocks across, is drawn up to twice as far
 * @param particleEvery a working machine's particle roll is made only on every n-th client tick on average
 */
public record ClientDetail(int itemDistance, int partDistance, int particleEvery) {
    public static final String ITEM_DISTANCE = "render.item_distance";
    public static final String PART_DISTANCE = "render.part_distance";
    public static final String PARTICLE_EVERY = "render.particle_every";
    public static final int MIN_DISTANCE = 8;
    public static final int MAX_DISTANCE = 128;
    public static final int MAX_PARTICLE_EVERY = 8;

    public ClientDetail {
        itemDistance = clamp(itemDistance, MIN_DISTANCE, MAX_DISTANCE);
        partDistance = clamp(partDistance, MIN_DISTANCE, MAX_DISTANCE);
        particleEvery = clamp(particleEvery, 1, MAX_PARTICLE_EVERY);
    }

    /** Draw distance of the water wheel. */
    public int wheelDistance() { return partDistance * 2; }

    /** Profile defaults; balanced is exactly the behaviour from before the profile existed. */
    public static ClientDetail defaults(PerformanceProfile profile) {
        PerformanceProfile p = profile == null ? PerformanceProfile.BALANCED : profile;
        return switch (p) {
            case PERFORMANCE -> new ClientDetail(24, 32, 2);
            case BALANCED -> new ClientDetail(64, 64, 1);
            case ULTRA -> new ClientDetail(64, 96, 1);
        };
    }

    /** Profile defaults overridden by each key explicitly set to an integer. */
    public static ClientDetail resolve(Map<String, String> values, PerformanceProfile profile) {
        ClientDetail base = defaults(profile);
        Map<String, String> v = values == null ? Map.of() : values;
        return new ClientDetail(explicit(v.get(ITEM_DISTANCE), base.itemDistance),
                explicit(v.get(PART_DISTANCE), base.partDistance),
                explicit(v.get(PARTICLE_EVERY), base.particleEvery));
    }

    /**
     * The rule shared by every module's performance knob: a whole number is explicit (clamped into its range by
     * the constructor); missing, blank, "auto", "profile" or other text leaves the profile's value.
     */
    private static int explicit(String value, int fallback) {
        if (value == null) return fallback;
        String v = value.trim();
        if (v.isEmpty() || v.equalsIgnoreCase("auto") || v.equalsIgnoreCase("profile")) return fallback;
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
