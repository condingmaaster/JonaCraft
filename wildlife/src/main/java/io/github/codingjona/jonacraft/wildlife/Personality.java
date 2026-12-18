package io.github.codingjona.jonacraft.wildlife;

/** Immutable traits, each clamped to 0..1 (NaN becomes the neutral 0.5). */
public record Personality(float curiosity, float courage, float sociability, float territoriality) {
    public static final Personality NEUTRAL = new Personality(0.5f, 0.5f, 0.5f, 0.5f);

    public Personality {
        curiosity = trait(curiosity);
        courage = trait(courage);
        sociability = trait(sociability);
        territoriality = trait(territoriality);
    }

    private static float trait(float value) {
        return value != value ? 0.5f : Needs.unit(value);
    }
}
