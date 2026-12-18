package io.github.codingjona.jonacraft.atmosphere.logic;

/** Volume sliders of the JonaCraft soundscape. Values are whole percent, 0..100. */
public enum VolumeGroup {
    /** Scales every JonaCraft atmosphere sound. */
    MASTER("master", 100),
    /** The wind / ambient bed of both biomes. Deliberately quiet by default. */
    WIND("wind", 40),
    LEAVES("leaves", 100),
    DRIPS("drips", 100),
    CREAK("creak", 100),
    WATER("water", 100),
    ANIMALS("animals", 100);

    public static final int MAX_PERCENT = 100;

    private final String key;
    private final int defaultPercent;

    VolumeGroup(String key, int defaultPercent) {
        this.key = key;
        this.defaultPercent = defaultPercent;
    }

    /** Config key suffix ({@code volume.<key>}) and translation key suffix. */
    public String key() { return key; }
    public int defaultPercent() { return defaultPercent; }

    /** The slider that controls an emitter type (never {@link #MASTER} or {@link #WIND}). */
    public static VolumeGroup of(EmitterType type) {
        return switch (type) {
            case SONGBIRD, OWL, RAVEN, WOODPECKER -> ANIMALS;
            case LEAF_RUSTLE, LEAF_FALL, LITTER_SCUTTLE -> LEAVES;
            case DRIP -> DRIPS;
            case TRUNK_CREAK -> CREAK;
            case WATER_TRICKLE -> WATER;
        };
    }

    public static int clampPercent(int percent) {
        return Math.max(0, Math.min(MAX_PERCENT, percent));
    }
}
