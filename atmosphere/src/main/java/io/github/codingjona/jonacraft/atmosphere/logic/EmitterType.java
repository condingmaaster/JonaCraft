package io.github.codingjona.jonacraft.atmosphere.logic;

/**
 * Kinds of positional sound emitters. Animal voices (no visible animal yet) are sparse and far away;
 * block-owned sounds carry the soundscape. All numbers are in client ticks (20 per second) or blocks.
 */
public enum EmitterType {
    //            key               sound event                    blockOwned cooldown      dur  minDist chance volume
    SONGBIRD("songbird", AtmosphereIds.SONGBIRD, false, 500, 1300, 60, 10, 0.50, 1.00),
    OWL("owl", AtmosphereIds.OWL, false, 1200, 3000, 90, 12, 0.50, 1.00),
    RAVEN("raven", AtmosphereIds.RAVEN, false, 2400, 6000, 50, 12, 0.30, 1.00),
    WOODPECKER("woodpecker", AtmosphereIds.WOODPECKER, false, 1800, 4200, 60, 10, 0.50, 1.00),
    LEAF_RUSTLE("leaf_rustle", AtmosphereIds.LEAF_RUSTLE, true, 70, 220, 70, 3, 0.35, 0.55),
    LEAF_FALL("leaf_fall", AtmosphereIds.LEAF_FALL, true, 200, 600, 40, 2, 0.25, 0.50),
    LITTER_SCUTTLE("litter_scuttle", AtmosphereIds.LITTER_SCUTTLE, true, 240, 700, 20, 3, 0.30, 0.45),
    DRIP("drip", AtmosphereIds.DRIP, true, 25, 90, 35, 1, 0.60, 0.50),
    TRUNK_CREAK("trunk_creak", AtmosphereIds.TRUNK_CREAK, true, 900, 2400, 70, 4, 0.40, 0.60),
    WATER_TRICKLE("water_trickle", AtmosphereIds.WATER_TRICKLE, true, 45, 110, 80, 0, 0.80, 0.45);

    private final String key;
    private final String soundEvent;
    private final boolean blockOwned;
    private final int cooldownMin;
    private final int cooldownMax;
    private final int durationTicks;
    private final int minDistance;
    private final double chance;
    private final double volume;

    EmitterType(String key, String soundEvent, boolean blockOwned, int cooldownMin, int cooldownMax, int durationTicks,
                int minDistance, double chance, double volume) {
        this.key = key;
        this.soundEvent = soundEvent;
        this.blockOwned = blockOwned;
        this.cooldownMin = cooldownMin;
        this.cooldownMax = cooldownMax;
        this.durationTicks = durationTicks;
        this.minDistance = minDistance;
        this.chance = chance;
        this.volume = volume;
    }

    /** Config key suffix ({@code emitter.<key>}). */
    public String key() { return key; }
    /** Path of the sound event in the {@code jonacraft_atmosphere} namespace. */
    public String soundEvent() { return soundEvent; }
    /** True for sounds owned by a block (BLOCKS category); false for animal voices (AMBIENT category). */
    public boolean blockOwned() { return blockOwned; }
    public int cooldownMin() { return cooldownMin; }
    public int cooldownMax() { return cooldownMax; }
    /** Approximate playback length, used for the concurrent-sound cap. */
    public int durationTicks() { return durationTicks; }
    /** Sources closer to the camera than this are rejected. */
    public int minDistance() { return minDistance; }
    public double baseChance() { return chance; }
    public double baseVolume() { return volume; }
}
