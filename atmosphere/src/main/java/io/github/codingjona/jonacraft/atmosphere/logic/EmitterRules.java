package io.github.codingjona.jonacraft.atmosphere.logic;

/** Pure gating and scaling rules of the positional emitters: biome, time of day, weather, geometry. */
public final class EmitterRules {
    /** Fixed sampling radius around the camera, in blocks. */
    public static final int RADIUS = 24;
    public static final int DAY_LENGTH = 24000;
    /** Leaves keep dripping for this long after rain stops. */
    public static final int DRIP_AFTER_RAIN_TICKS = 2400;
    public static final int MIN_BIRD_HEIGHT = 3;
    public static final int MIN_HIGH_PERCH = 5;
    public static final int MIN_TRUNK_BELOW = 4;
    public static final int MIN_CANOPY_ABOVE_FOR_CREAK = 10;

    public enum BiomeKind { MAPLE_WOOD, OLD_GROWTH_REDWOOD, OTHER }

    public enum BlockKind { LEAVES, LOG, LEAF_LITTER, FLOWING_WATER }

    /**
     * World state at the camera.
     *
     * @param dayTime        time of day, any long (normalised internally to 0..23999)
     * @param ticksSinceRain client ticks since it last rained (0 while raining)
     */
    public record Conditions(BiomeKind biome, long dayTime, boolean raining, boolean thundering, int ticksSinceRain) {
        public Conditions {
            if (biome == null) throw new IllegalArgumentException("biome");
            dayTime = Math.floorMod(dayTime, (long) DAY_LENGTH);
            ticksSinceRain = Math.max(0, ticksSinceRain);
            raining = raining || thundering;
        }
        public boolean day() { return dayTime < 12000 || dayTime >= 23000; }
        public boolean night() { return dayTime >= 13000 && dayTime < 23000; }
        public boolean dawn() { return dayTime >= 23000 || dayTime < 1500; }
        public boolean wetLeaves() { return raining || ticksSinceRain < DRIP_AFTER_RAIN_TICKS; }
    }

    /**
     * One sampled block.
     *
     * @param distance     distance from the camera in blocks
     * @param aboveCamera  block height minus camera height
     * @param skyAccess    the block above can see the sky
     * @param exposedSide  (logs) at least one horizontal neighbour is air
     * @param trunkBelow   (logs) consecutive log blocks directly below, capped by the caller
     * @param canopyAbove  (logs) blocks between this block and the top of the column
     * @param airBelow     (leaves) the block below is air
     */
    public record Candidate(BlockKind kind, double distance, int aboveCamera, boolean skyAccess, boolean exposedSide,
                            int trunkBelow, int canopyAbove, boolean airBelow) {
        public Candidate {
            if (kind == null) throw new IllegalArgumentException("kind");
        }
    }

    private EmitterRules() {}

    public static boolean eligible(EmitterType type, Conditions c, Candidate b) {
        if (c.biome() == BiomeKind.OTHER) return false;
        if (!(b.distance() >= type.minDistance()) || b.distance() > RADIUS) return false;   // also rejects NaN
        boolean leaves = b.kind() == BlockKind.LEAVES;
        boolean log = b.kind() == BlockKind.LOG;
        return switch (type) {
            case SONGBIRD -> leaves && b.skyAccess() && c.day() && !c.raining() && b.aboveCamera() >= MIN_BIRD_HEIGHT;
            case OWL -> leaves && c.night() && c.biome() == BiomeKind.OLD_GROWTH_REDWOOD && !c.thundering()
                    && b.aboveCamera() >= MIN_HIGH_PERCH;
            case RAVEN -> leaves && b.skyAccess() && c.day() && !c.thundering() && b.aboveCamera() >= MIN_HIGH_PERCH;
            case WOODPECKER -> log && b.exposedSide() && c.day() && !c.raining() && b.trunkBelow() >= MIN_TRUNK_BELOW
                    && b.aboveCamera() >= 2;
            case LEAF_RUSTLE -> leaves;
            case LEAF_FALL -> leaves && b.airBelow() && c.biome() == BiomeKind.MAPLE_WOOD && !c.raining();
            case LITTER_SCUTTLE -> b.kind() == BlockKind.LEAF_LITTER && !c.raining();
            case DRIP -> leaves && b.airBelow() && c.wetLeaves();
            case TRUNK_CREAK -> log && c.biome() == BiomeKind.OLD_GROWTH_REDWOOD && b.trunkBelow() >= MIN_TRUNK_BELOW
                    && b.canopyAbove() >= MIN_CANOPY_ABOVE_FOR_CREAK;
            case WATER_TRICKLE -> b.kind() == BlockKind.FLOWING_WATER;
        };
    }

    /** 1 in calm weather, stronger in rain and thunder; drives rustle rate and loudness. */
    public static double windFactor(Conditions c) {
        return c.thundering() ? 2.0 : c.raining() ? 1.5 : 1.0;
    }

    /** Probability in [0,1] that an eligible, ready emitter actually fires for one sampled block. */
    public static double chance(EmitterType type, Conditions c) {
        double chance = type.baseChance();
        if (type == EmitterType.SONGBIRD && c.dawn()) chance *= 1.5;
        if (type == EmitterType.LEAF_RUSTLE) chance *= windFactor(c);
        return clamp(chance, 0.0, 1.0);
    }

    /** Cooldown in ticks after an emission; {@code roll} in [0,1). Never below 1. */
    public static int cooldown(EmitterType type, Conditions c, double roll) {
        double ticks = type.cooldownMin() + clamp(roll, 0.0, 1.0) * (type.cooldownMax() - type.cooldownMin());
        if (type == EmitterType.LEAF_RUSTLE) ticks /= windFactor(c);
        if (type == EmitterType.DRIP && c.raining()) ticks *= 0.6;
        return Math.max(1, (int) Math.round(ticks));
    }

    /** Playback volume in (0,1]; never above 1 so the attenuation distance from sounds.json stays authoritative. */
    public static float volume(EmitterType type, Conditions c, double roll) {
        double volume = type.baseVolume() * (0.85 + 0.30 * clamp(roll, 0.0, 1.0));
        if (type == EmitterType.LEAF_RUSTLE) volume *= 0.7 + 0.3 * windFactor(c);
        return (float) clamp(volume, 0.05, 1.0);
    }

    /** Small natural pitch variation, 0.92..1.08. */
    public static float pitch(double roll) {
        return (float) (0.92 + 0.16 * clamp(roll, 0.0, 1.0));
    }

    private static double clamp(double value, double min, double max) {
        if (Double.isNaN(value)) return min;
        return Math.max(min, Math.min(max, value));
    }
}
