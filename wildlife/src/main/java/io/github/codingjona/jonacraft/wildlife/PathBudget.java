package io.github.codingjona.jonacraft.wildlife;

/**
 * Per-tick allowance for new path requests. Callers ask before computing a path; when the tick's allowance is
 * used up they wait. A caller that keeps being refused gets a bounded number of tries before it must fall back
 * to idling, and an individual may only ask on its own stagger slot unless it is urgent.
 */
public final class PathBudget {
    public static final int DEFAULT_PER_TICK = 6;
    public static final int STAGGER = 4;
    public static final int MAX_STARVED_TRIES = 20;

    private final int perTick;
    private long tick = Long.MIN_VALUE;
    private int used;
    private long granted;
    private long refused;

    public PathBudget(int perTick) {
        this.perTick = Math.max(1, Math.min(64, perTick));
    }

    /** True when the request may compute a path now. Urgent requests (fleeing) ignore the stagger slot. */
    public boolean tryAcquire(long now, int entityId, boolean urgent) {
        if (now != tick) {
            tick = now;
            used = 0;
        }
        if (!urgent && Math.floorMod(now + entityId, (long) STAGGER) != 0) return false;
        if (used >= perTick) {
            refused++;
            return false;
        }
        used++;
        granted++;
        return true;
    }

    /** Whether a caller refused this many times in a row should give up and idle. */
    /** The next tick after {@code now} that is this entity's stagger slot (where a non-urgent request may ask). */
    public static long nextSlot(long now, int entityId) {
        return now + (STAGGER - Math.floorMod(now + entityId, (long) STAGGER));
    }

    public static boolean starved(int consecutiveRefusals) {
        return consecutiveRefusals >= MAX_STARVED_TRIES;
    }

    public int perTick() { return perTick; }
    public long granted() { return granted; }
    public long refused() { return refused; }
}
