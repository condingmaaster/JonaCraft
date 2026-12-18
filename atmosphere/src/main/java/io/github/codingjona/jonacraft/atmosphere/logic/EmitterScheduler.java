package io.github.codingjona.jonacraft.atmosphere.logic;

import java.util.Arrays;
import java.util.function.DoubleSupplier;

/**
 * Bounded scheduler of the positional emitters: per-type cooldowns, a global minimum gap so sources
 * rotate instead of bursting, a cap on concurrently playing emitter sounds and a fixed block-sample
 * budget per tick. Pure Java; the client only feeds it sampled blocks and plays what it returns.
 * Time is a monotonically increasing client tick counter owned by the caller.
 */
public final class EmitterScheduler {
    /** Hard cap of random block samples per client tick. */
    public static final int MAX_SAMPLES_PER_TICK = 3;
    /** Hard cap of emitter sounds considered playing at the same time. */
    public static final int MAX_CONCURRENT = 4;
    /** Minimum ticks between any two emissions. */
    public static final int MIN_GAP_TICKS = 12;
    private static final int RAIN_MEMORY_CAP = 1_000_000;

    /** A sound to play now. */
    public record Emission(EmitterType type, float volume, float pitch) {}

    private static final EmitterType[] TYPES = EmitterType.values();
    private final long[] nextAllowed = new long[TYPES.length];
    private final long[] activeUntil = new long[MAX_CONCURRENT];
    private long lastEmission = Long.MIN_VALUE / 2;
    private int ticksSinceRain = RAIN_MEMORY_CAP;

    /**
     * Forgets all state (new world) and staggers the first emission of every type, so nothing fires
     * all at once right after joining.
     */
    public void reset(long now, DoubleSupplier rolls) {
        for (EmitterType type : TYPES) {
            nextAllowed[type.ordinal()] = now + Math.round(clamp01(rolls.getAsDouble()) * type.cooldownMin());
        }
        Arrays.fill(activeUntil, Long.MIN_VALUE);
        lastEmission = now - MIN_GAP_TICKS;
        ticksSinceRain = RAIN_MEMORY_CAP;
    }

    /** Call once per tick. */
    public void observeWeather(boolean raining) {
        ticksSinceRain = raining ? 0 : Math.min(RAIN_MEMORY_CAP, ticksSinceRain + 1);
    }

    public int ticksSinceRain() {
        return ticksSinceRain;
    }

    /** Number of block samples the client may take this tick (0 when disabled or outside the biomes). */
    public int sampleBudget(EmitterConfig config, EmitterRules.BiomeKind biome) {
        if (!config.masterEnabled() || biome == EmitterRules.BiomeKind.OTHER || config.enabledCount() == 0) return 0;
        return MAX_SAMPLES_PER_TICK;
    }

    public int activeCount(long now) {
        int count = 0;
        for (long until : activeUntil) if (until > now) count++;
        return count;
    }

    public boolean ready(EmitterType type, long now) {
        return now >= nextAllowed[type.ordinal()];
    }

    /**
     * Offers one sampled block. Returns the emission to play, or null. Consumes at most five rolls
     * (each expected in [0,1)). At most one emission per call; state only changes on success.
     */
    public Emission offer(EmitterConfig config, EmitterRules.Conditions conditions, EmitterRules.Candidate candidate,
                          long now, DoubleSupplier rolls) {
        if (!config.masterEnabled()) return null;
        if (now - lastEmission < MIN_GAP_TICKS) return null;
        int slot = freeSlot(now);
        if (slot < 0) return null;
        EmitterType[] ready = new EmitterType[TYPES.length];
        int count = 0;
        for (EmitterType type : TYPES) {
            if (config.enabled(type) && ready(type, now) && EmitterRules.eligible(type, conditions, candidate)) {
                ready[count++] = type;
            }
        }
        if (count == 0) return null;
        EmitterType type = ready[Math.min(count - 1, (int) (clamp01(rolls.getAsDouble()) * count))];
        if (!(rolls.getAsDouble() < EmitterRules.chance(type, conditions))) return null;
        nextAllowed[type.ordinal()] = now + EmitterRules.cooldown(type, conditions, rolls.getAsDouble());
        activeUntil[slot] = now + type.durationTicks();
        lastEmission = now;
        return new Emission(type, EmitterRules.volume(type, conditions, rolls.getAsDouble()),
                EmitterRules.pitch(rolls.getAsDouble()));
    }

    private int freeSlot(long now) {
        for (int i = 0; i < activeUntil.length; i++) if (activeUntil[i] <= now) return i;
        return -1;
    }

    private static double clamp01(double value) {
        if (Double.isNaN(value)) return 0.0;
        return Math.max(0.0, Math.min(1.0, value));
    }
}
