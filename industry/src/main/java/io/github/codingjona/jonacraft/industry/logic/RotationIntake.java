package io.github.codingjona.jonacraft.industry.logic;

/**
 * What a shaft or machine currently receives. Pure arithmetic, no Minecraft types, single-threaded.
 *
 * <p>Sources do not push power every tick. They grant a <em>lease</em>: "this many power units per tick
 * until that game tick". A source renews its lease about once a second; when the line is cut, the source
 * is removed or its chunk unloads, the lease just runs out. Nothing has to search for the lost source.
 *
 * <p>Invariants: at most {@link #SLOTS} leases, one per source key; a lease never lasts longer than
 * {@link #MAX_LEASE} ticks from the tick it is read at (which also discards leases after the clock jumped
 * backwards); the combined rate is within 0..{@link RotationNetwork#MAX_POWER}; nothing is persisted.
 */
public final class RotationIntake {
    public static final int SLOTS = 6;
    /** Longest validity of one lease in ticks. */
    public static final int MAX_LEASE = 40;
    /** Power units that make one unit of machine rotation (see {@link MillState}). */
    public static final int POWER_PER_ROTATION = 4;

    private final long[] keys = new long[SLOTS];
    private final int[] rates = new int[SLOTS];
    private final long[] until = new long[SLOTS];
    /** What each source said about its network with the lease (the number of machines it reaches). */
    private final int[] infos = new int[SLOTS];
    /** The number of belts each source's evaluation reached, sent with the lease like {@link #infos}. */
    private final int[] beltInfos = new int[SLOTS];
    private int fraction;
    private int lastRate;

    /**
     * Grants or renews the lease of one source; a rate of zero or less withdraws it. Returns false when
     * all slots are taken by other live sources (the offer is ignored).
     */
    public boolean offer(long sourceKey, int rate, long now, int leaseTicks) {
        return offer(sourceKey, rate, now, leaseTicks, 0);
    }

    /**
     * As {@link #offer(long, int, long, int)}, with a small number the source adds about its network
     * ({@code info}: the machines its evaluation reached, clamped to 0..{@link RotationNetwork#MAX_NODES}).
     * It lives and expires with the lease; only the power gauge reads it.
     */
    public boolean offer(long sourceKey, int rate, long now, int leaseTicks, int info) {
        return offer(sourceKey, rate, now, leaseTicks, info, 0);
    }

    /**
     * As {@link #offer(long, int, long, int, int)}, with the number of belts the evaluation reached as well
     * ({@code belts}, clamped to 0..{@link RotationNetwork#MAX_BELTS}); {@code info} then counts machines only.
     */
    public boolean offer(long sourceKey, int rate, long now, int leaseTicks, int info, int belts) {
        int slot = -1;
        for (int i = 0; i < SLOTS; i++) {
            if (rates[i] > 0 && keys[i] == sourceKey) {
                slot = i;
                break;
            }
            if (slot < 0 && !live(i, now)) slot = i;
        }
        if (slot < 0) return false;
        boolean own = rates[slot] > 0 && keys[slot] == sourceKey;
        if (rate <= 0 || leaseTicks <= 0) {
            if (own) rates[slot] = 0;
            return true;
        }
        keys[slot] = sourceKey;
        rates[slot] = Math.min(rate, RotationNetwork.MAX_POWER);
        until[slot] = now + Math.min(leaseTicks, MAX_LEASE);
        infos[slot] = Math.max(0, Math.min(RotationNetwork.MAX_NODES, info));
        beltInfos[slot] = Math.max(0, Math.min(RotationNetwork.MAX_BELTS, belts));
        return true;
    }

    /** Combined power per tick of all live leases at {@code now}; expired leases are dropped. */
    public int rate(long now) {
        int sum = 0;
        for (int slot = 0; slot < SLOTS; slot++) {
            if (rates[slot] <= 0) continue;
            if (live(slot, now)) sum += rates[slot];
            else rates[slot] = 0;
        }
        lastRate = Math.min(sum, RotationNetwork.MAX_POWER);
        return lastRate;
    }

    /**
     * One tick of intake for a machine: whole rotation units gained this tick. The part of the power that
     * does not make a whole unit is carried to the next tick and forgotten once nothing arrives any more.
     */
    public int draw(long now) {
        int rate = rate(now);
        if (rate <= 0) {
            fraction = 0;
            return 0;
        }
        fraction += rate;
        int units = fraction / POWER_PER_ROTATION;
        fraction -= units * POWER_PER_ROTATION;
        return units;
    }

    /** Number of sources with a live lease at {@code now}. */
    public int sources(long now) {
        int count = 0;
        for (int slot = 0; slot < SLOTS; slot++) if (live(slot, now)) count++;
        return count;
    }

    /** Largest {@code info} of the live leases at {@code now}; 0 without any. */
    public int info(long now) {
        int most = 0;
        for (int slot = 0; slot < SLOTS; slot++) if (live(slot, now)) most = Math.max(most, infos[slot]);
        return most;
    }

    /** {@code belts} of the live lease with the largest {@code info} (ties: the most belts); 0 without any. */
    public int belts(long now) {
        int most = -1;
        int belts = 0;
        for (int slot = 0; slot < SLOTS; slot++) {
            if (!live(slot, now)) continue;
            if (infos[slot] > most || (infos[slot] == most && beltInfos[slot] > belts)) {
                most = infos[slot];
                belts = beltInfos[slot];
            }
        }
        return belts;
    }

    /** The rate computed by the last {@link #rate} or {@link #draw}. */
    public int lastRate() { return lastRate; }

    public void clear() {
        for (int slot = 0; slot < SLOTS; slot++) rates[slot] = 0;
        fraction = 0;
        lastRate = 0;
    }

    private boolean live(int slot, long now) {
        return rates[slot] > 0 && until[slot] > now && until[slot] - now <= MAX_LEASE;
    }
}
