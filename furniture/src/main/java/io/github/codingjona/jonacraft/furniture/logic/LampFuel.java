package io.github.codingjona.jonacraft.furniture.logic;

/**
 * Fuel arithmetic of the oil lamp, free of Minecraft classes so the self-test can run it. Fuel is counted in game
 * ticks of light. A lit lamp is checked by a scheduled block tick at most every {@link #CHECK_INTERVAL} ticks; each
 * check charges the game time since the last check, capped at one interval, so time while the chunk was unloaded
 * (scheduled ticks pause with the chunk, game time does not) is never charged beyond one interval.
 */
public final class LampFuel {
    /** One bottle of lamp oil: 20 minutes of light. */
    public static final int TICKS_PER_BOTTLE = 20 * 60 * 20;
    /** Bottles the tank holds. */
    public static final int BOTTLES = 4;
    public static final int CAPACITY = TICKS_PER_BOTTLE * BOTTLES;
    /** Ticks between two checks of a lit lamp (10 seconds). */
    public static final int CHECK_INTERVAL = 200;
    /** Visible fill levels of the model (block state {@code oil}, 0 = empty). */
    public static final int LEVELS = 3;

    private LampFuel() {
    }

    /** Saved or commanded values outside 0..capacity are brought back into range. */
    public static int clamp(long fuel) {
        return (int) Math.max(0, Math.min(CAPACITY, fuel));
    }

    /** A bottle is accepted only when all of it fits, so no oil is ever lost by filling. */
    public static boolean canFill(int fuel) {
        return clamp(fuel) + TICKS_PER_BOTTLE <= CAPACITY;
    }

    /** Fuel after pouring in one bottle; unchanged when it does not fit. */
    public static int fill(int fuel) {
        return canFill(fuel) ? clamp(fuel) + TICKS_PER_BOTTLE : clamp(fuel);
    }

    /** Ticks to charge for a check at {@code now} after the last one at {@code last}: 0..{@link #CHECK_INTERVAL}. */
    public static long charge(long now, long last) {
        if (last > now) {
            return 0;
        }
        long elapsed = now - last;
        // Overflow (a hand-edited clock far below zero) reads as a long gap: one interval, never a frozen lamp.
        return elapsed < 0 ? CHECK_INTERVAL : Math.min(CHECK_INTERVAL, elapsed);
    }

    /** Fuel left after burning from {@code last} to {@code now}; never negative. */
    public static int burn(int fuel, long now, long last) {
        return clamp(clamp(fuel) - charge(now, last));
    }

    public static boolean canBurn(int fuel, boolean underWater) {
        return fuel > 0 && !underWater;
    }

    /** Delay of the next check: one interval, or less when the oil runs out earlier, never 0. */
    public static int nextCheck(int fuel) {
        return (int) Math.max(1, Math.min(CHECK_INTERVAL, clamp(fuel)));
    }

    /** Visible level: 0 only when empty, then thirds of the tank rounded up (1..3). */
    public static int level(int fuel) {
        int f = clamp(fuel);
        if (f == 0) {
            return 0;
        }
        return (int) Math.min(LEVELS, ((long) f * LEVELS + CAPACITY - 1) / CAPACITY);
    }
}
