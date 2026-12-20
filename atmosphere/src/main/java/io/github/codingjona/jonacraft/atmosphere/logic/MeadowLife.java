package io.github.codingjona.jonacraft.atmosphere.logic;

import java.util.Locale;
import java.util.function.DoubleSupplier;

/**
 * Rare, quiet insects in sheltered grass: a grasshopper phrase now and then on warm dry days, crickets at dusk
 * and, more sparsely, through the night. One random column near the camera is offered per tick; a spot counts
 * when a grass, fern, heather or flower plant stands on it under open sky, the biome is warm enough and the
 * mountain wind is low (ridges stay quiet). Per-kind cooldowns, one insect at a time. Pure Java.
 */
public final class MeadowLife {
    /** Sampling radius around the camera; each insect also has its own, smaller audible limit. */
    public static final int RADIUS = 15;
    public static final int MIN_DISTANCE = 4;
    /** Mountain wind level above which no insect is heard. */
    public static final double MAX_WIND = 0.35;
    /** Biome base temperature below which no insect is heard (vanilla: plains 0.8, meadow 0.5, taiga 0.25). */
    public static final float MIN_TEMPERATURE = 0.45f;
    public static final int DAY_START = 1000;
    public static final int DAY_END = 11000;
    public static final int DUSK_START = 12000;
    public static final int DUSK_END = 14500;
    public static final int NIGHT_END = 22500;

    public enum Insect {
        //          key            sound event               cooldown       dur  volume  max distance
        GRASSHOPPER("grasshopper", AtmosphereIds.GRASSHOPPER, 400, 1200, 40, 0.80, 11),
        CRICKET("cricket", AtmosphereIds.CRICKET, 140, 420, 40, 0.80, 15);

        private final String key;
        private final String soundEvent;
        private final int cooldownMin;
        private final int cooldownMax;
        private final int durationTicks;
        private final double volume;
        private final int maxDistance;

        Insect(String key, String soundEvent, int cooldownMin, int cooldownMax, int durationTicks, double volume,
               int maxDistance) {
            this.key = key;
            this.soundEvent = soundEvent;
            this.cooldownMin = cooldownMin;
            this.cooldownMax = cooldownMax;
            this.durationTicks = durationTicks;
            this.volume = volume;
            this.maxDistance = maxDistance;
        }

        public String key() { return key; }
        public String soundEvent() { return soundEvent; }
        public int cooldownMin() { return cooldownMin; }
        public int cooldownMax() { return cooldownMax; }
        public int durationTicks() { return durationTicks; }
        public double baseVolume() { return volume; }
        /**
         * Farthest spot (blocks) this insect is placed at: below its {@code attenuation_distance} in sounds.json
         * (checked by the self-test), so no emission is silent and wastes a cooldown.
         */
        public int maxDistance() { return maxDistance; }
    }

    /**
     * One sampled spot.
     *
     * @param distance    from the camera, blocks
     * @param grassy      a grass/fern/heather/flower plant stands on the surface block
     * @param skyAccess   the plant can see the sky
     * @param temperature biome base temperature at the spot
     */
    public record Spot(double distance, boolean grassy, boolean skyAccess, float temperature) {}

    /** A sound to play now. */
    public record Emission(Insect insect, float volume, float pitch) {}

    private static final Insect[] INSECTS = Insect.values();
    private final long[] nextAllowed = new long[INSECTS.length];
    private long activeUntil;

    /** True for block id paths of plants insects sit in: grass, ferns, heather (not the grass block itself). */
    public static boolean grassyPlant(String path) {
        if (path == null) return false;
        String p = path.toLowerCase(Locale.ROOT).replace('\\', '/');
        int slash = p.lastIndexOf('/');
        if (slash >= 0) p = p.substring(slash + 1);
        if (p.endsWith("_block") || p.contains("seagrass") || p.startsWith("dead_")) return false;
        return p.contains("grass") || p.contains("fern") || p.contains("heather");
    }

    /** Chance 0..1 that an eligible insect is heard from one offered spot at this time of day (0 when silent). */
    public static double chance(Insect insect, long dayTime) {
        long t = Math.floorMod(dayTime, (long) EmitterRules.DAY_LENGTH);
        return switch (insect) {
            case GRASSHOPPER -> t >= DAY_START && t < DAY_END ? 0.25 : 0.0;
            case CRICKET -> t >= DUSK_START && t < DUSK_END ? 0.5 : t >= DUSK_END && t < NIGHT_END ? 0.12 : 0.0;
        };
    }

    /** Whether the spot and the weather allow this insect at all. */
    public static boolean eligible(Insect insect, Spot spot, long dayTime, boolean raining, double wind) {
        if (raining || !(wind <= MAX_WIND) || chance(insect, dayTime) <= 0.0) return false;
        if (!spot.grassy() || !spot.skyAccess() || !(spot.temperature() >= MIN_TEMPERATURE)) return false;
        return spot.distance() >= MIN_DISTANCE && spot.distance() <= insect.maxDistance();
    }

    /** True when any insect could be heard now, so the client may skip sampling otherwise. */
    public static boolean active(long dayTime, boolean raining, double wind) {
        if (raining || !(wind <= MAX_WIND)) return false;
        for (Insect insect : INSECTS) if (chance(insect, dayTime) > 0.0) return true;
        return false;
    }

    /** Forgets state and staggers the first sounds. */
    public void reset(long now, DoubleSupplier rolls) {
        for (Insect insect : INSECTS) {
            nextAllowed[insect.ordinal()] = now + Math.round(clamp01(rolls.getAsDouble()) * insect.cooldownMin());
        }
        activeUntil = Long.MIN_VALUE;
    }

    /** Offers one spot; returns what to play, or null. Consumes at most three rolls. State changes only on success. */
    public Emission offer(Spot spot, long dayTime, boolean raining, double wind, long now, DoubleSupplier rolls) {
        if (now < activeUntil) return null;
        for (Insect insect : INSECTS) {
            if (now < nextAllowed[insect.ordinal()] || !eligible(insect, spot, dayTime, raining, wind)) continue;
            if (!(rolls.getAsDouble() < chance(insect, dayTime))) return null;
            double roll = clamp01(rolls.getAsDouble());
            nextAllowed[insect.ordinal()] = now + insect.cooldownMin()
                    + Math.round(roll * (insect.cooldownMax() - insect.cooldownMin()));
            activeUntil = now + insect.durationTicks();
            double pitchRoll = clamp01(rolls.getAsDouble());
            float volume = (float) Math.max(0.05, Math.min(1.0, insect.baseVolume() * (0.8 + 0.4 * roll)));
            return new Emission(insect, volume, (float) (0.94 + 0.12 * pitchRoll));
        }
        return null;
    }

    public boolean ready(Insect insect, long now) {
        return now >= nextAllowed[insect.ordinal()];
    }

    private static double clamp01(double value) {
        if (Double.isNaN(value)) return 0.0;
        return Math.max(0.0, Math.min(1.0, value));
    }
}
