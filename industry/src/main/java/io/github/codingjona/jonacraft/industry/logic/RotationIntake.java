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
    /** What each source said about its network with the lease; see {@link Line}. */
    private final Line[] lines = new Line[SLOTS];
    private int fraction;
    private int lastRate;
    private int lastStage;
    private int lastForce;

    {
        java.util.Arrays.fill(lines, Line.NONE);
    }

    /**
     * What a source tells about its network along with a lease. All values are clamped to their bounds.
     * {@code supply} is the whole power the source offers, {@code machines} and {@code belts} what its
     * evaluation reached, {@code unmetNeed} the largest minimum force among the machines that got less than
     * it, and {@code unmetGets} what that machine got (both 0 when every machine reached has enough);
     * {@code unmetGear} is the gear stage of that machine. {@code gear} is the gear stage of the part holding
     * the lease (see {@link GearStage}); {@code jam} says the evaluation found gears that contradict each
     * other (the lease then carries no power at all) and {@code limit} that a gear in it passes no rotation
     * because it would exceed {@link GearStage#MAX_STAGE}.
     */
    public record Line(int supply, int machines, int belts, int unmetNeed, int unmetGets, int beltCost,
                       int gear, int unmetGear, boolean jam, boolean limit) {
        public static final Line NONE = new Line(0, 0, 0, 0, 0, 0);

        /** A line without gears whose belt cost is given. */
        public Line(int supply, int machines, int belts, int unmetNeed, int unmetGets, int beltCost) {
            this(supply, machines, belts, unmetNeed, unmetGets, beltCost, 0, 0, false, false);
        }

        /** A line whose belt cost follows from the belt count by the current rule. */
        public Line(int supply, int machines, int belts, int unmetNeed, int unmetGets) {
            this(supply, machines, belts, unmetNeed, unmetGets, RotationNetwork.lineCost(Math.max(0, belts)));
        }

        public Line {
            supply = Math.max(0, Math.min(RotationNetwork.MAX_POWER, supply));
            machines = Math.max(0, Math.min(RotationNetwork.MAX_NODES, machines));
            belts = Math.max(0, Math.min(RotationNetwork.MAX_BELTS, belts));
            unmetNeed = Math.max(0, Math.min(RotationNetwork.MAX_POWER * 4, unmetNeed));
            unmetGets = Math.max(0, Math.min(RotationNetwork.MAX_POWER * 4, unmetGets));
            beltCost = Math.max(0, Math.min(RotationNetwork.MAX_BELTS, beltCost));
            gear = GearStage.clamp(gear);
            unmetGear = GearStage.clamp(unmetGear);
        }

        /** The same line as told to a part at another gear stage. */
        public Line at(int stage) {
            return new Line(supply, machines, belts, unmetNeed, unmetGets, beltCost, stage, unmetGear, jam, limit);
        }
    }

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
        return offer(sourceKey, rate, now, leaseTicks, new Line(0, info, belts, 0, 0));
    }

    /** As {@link #offer(long, int, long, int, int, int)}, with everything the source knows about its line. */
    public boolean offer(long sourceKey, int rate, long now, int leaseTicks, Line line) {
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
        lines[slot] = line == null ? Line.NONE : line;
        return true;
    }

    /**
     * Combined power per tick of all live leases at {@code now}; expired leases are dropped. A lease that
     * reports a gear conflict counts for nothing, and leases that sit at different gear stages cancel each
     * other: the part is then told to have no power ({@link #jammed}). Also computes {@link #lastStage} and
     * {@link #lastForce}.
     */
    public int rate(long now) {
        int sum = 0;
        int stage = 0;
        boolean seen = false;
        boolean mismatch = false;
        for (int slot = 0; slot < SLOTS; slot++) {
            if (rates[slot] <= 0) continue;
            if (!live(slot, now)) {
                rates[slot] = 0;
                continue;
            }
            if (lines[slot].jam()) continue;
            sum += rates[slot];
            if (seen && lines[slot].gear() != stage) mismatch = true;
            stage = lines[slot].gear();
            seen = true;
        }
        if (mismatch) sum = 0;
        lastRate = Math.min(sum, RotationNetwork.MAX_POWER);
        lastStage = mismatch ? 0 : stage;
        lastForce = GearStage.force(lastRate, lastStage);
        return lastRate;
    }

    /**
     * Whether a gear conflict keeps this part from turning: a live lease says the gears of its network
     * contradict each other, or live leases come at different gear stages. Only meaningful without power
     * ({@link #lastRate} 0); a part another source still drives is not jammed by this.
     */
    public boolean jammed(long now) {
        int stage = 0;
        boolean seen = false;
        for (int slot = 0; slot < SLOTS; slot++) {
            if (!live(slot, now)) continue;
            if (lines[slot].jam()) return true;
            if (seen && lines[slot].gear() != stage) return true;
            stage = lines[slot].gear();
            seen = true;
        }
        return false;
    }

    /** True when a live lease says a gear in its network is past the limit and passes no rotation. */
    public boolean gearLimit(long now) {
        for (int slot = 0; slot < SLOTS; slot++) if (live(slot, now) && lines[slot].limit()) return true;
        return false;
    }

    /** Gear stage of the part at the last {@link #rate} (0 without power or with conflicting stages). */
    public int lastStage() { return lastStage; }

    /** Force at the last {@link #rate}: {@link GearStage#force} of the power and the stage. What minimums are checked against. */
    public int lastForce() { return lastForce; }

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
        for (int slot = 0; slot < SLOTS; slot++) if (live(slot, now)) most = Math.max(most, lines[slot].machines());
        return most;
    }

    /** {@code belts} of the live lease with the largest {@code info} (ties: the most belts); 0 without any. */
    public int belts(long now) {
        int most = -1;
        int belts = 0;
        for (int slot = 0; slot < SLOTS; slot++) {
            if (!live(slot, now)) continue;
            if (lines[slot].machines() > most || (lines[slot].machines() == most && lines[slot].belts() > belts)) {
                most = lines[slot].machines();
                belts = lines[slot].belts();
            }
        }
        return belts;
    }

    /** {@link Line#beltCost} of the live lease with the largest machine count (as {@link #belts}); 0 without any. */
    public int beltCost(long now) {
        int most = -1;
        int cost = 0;
        for (int slot = 0; slot < SLOTS; slot++) {
            if (!live(slot, now)) continue;
            if (lines[slot].machines() > most || (lines[slot].machines() == most && lines[slot].beltCost() > cost)) {
                most = lines[slot].machines();
                cost = lines[slot].beltCost();
            }
        }
        return cost;
    }

    /** Combined {@link Line#supply} of the live leases: what the lines reaching this part offer in total. */
    public int supply(long now) {
        int sum = 0;
        for (int slot = 0; slot < SLOTS; slot++) if (live(slot, now)) sum += lines[slot].supply();
        return Math.min(sum, RotationNetwork.MAX_POWER * SLOTS);
    }

    /**
     * The unmet need of the live lease with the largest one (ties: the smaller share) as
     * {@code {need, gets, gear}}: the most force a machine on the line needs but does not get, what it gets
     * (both as force, see {@link GearStage#force}) and its gear stage. {@code {0, 0, 0}} when no machine is short.
     */
    public int[] unmet(long now) {
        int need = 0;
        int gets = 0;
        int gear = 0;
        for (int slot = 0; slot < SLOTS; slot++) {
            if (!live(slot, now)) continue;
            Line line = lines[slot];
            if (line.unmetNeed() > need || (need > 0 && line.unmetNeed() == need && line.unmetGets() < gets)) {
                need = line.unmetNeed();
                gets = line.unmetGets();
                gear = line.unmetGear();
            }
        }
        return new int[]{need, gets, gear};
    }

    /** The rate computed by the last {@link #rate} or {@link #draw}. */
    public int lastRate() { return lastRate; }

    public void clear() {
        for (int slot = 0; slot < SLOTS; slot++) rates[slot] = 0;
        fraction = 0;
        lastRate = 0;
        lastStage = 0;
        lastForce = 0;
    }

    private boolean live(int slot, long now) {
        return rates[slot] > 0 && until[slot] > now && until[slot] - now <= MAX_LEASE;
    }
}
