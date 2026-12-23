package io.github.codingjona.jonacraft.industry.logic;

/**
 * Arithmetic of the small low-voltage network: generators turn the rotation they receive into energy units (EU)
 * one to one, cables carry them without limit, motors turn EU back into rotation at 3 for 4 (one quarter is lost
 * as heat). One tier, no storage yet. Pure integers, deterministic, no allocation beyond the result array.
 */
public final class ElectricNet {
    /** Parts (cables, generators, motors) examined per evaluation. */
    public static final int MAX_NODES = 128;
    /** What one motor asks for: 8 EU make 6 rotation power, enough for a screw press. */
    public static final int MOTOR_DEMAND = 8;
    private static final int EFFICIENCY_NUM = 3;
    private static final int EFFICIENCY_DEN = 4;

    private ElectricNet() {}

    /** Rotation power a motor delivers for the energy it got. */
    public static int motorPower(int eu) {
        return Math.max(0, eu) * EFFICIENCY_NUM / EFFICIENCY_DEN;
    }

    /**
     * Fair split of {@code supply} between consumers wanting {@code demands}: nobody gets more than asked, the
     * rest is shared equally among those still short, and the indivisible remainder goes one unit at a time to
     * consumers starting at {@code turn} (so it rotates between evaluations). Never hands out more than the supply.
     */
    public static int[] share(int supply, int[] demands, int turn) {
        int n = demands.length;
        int[] grants = new int[n];
        int remaining = Math.max(0, supply);
        while (remaining > 0) {
            int short_ = 0;
            for (int i = 0; i < n; i++) if (grants[i] < demands[i]) short_++;
            if (short_ == 0) break;
            int each = remaining / short_;
            if (each == 0) {
                // Fewer units than short consumers: one each, from the turn onwards.
                int start = Math.floorMod(turn, n);
                for (int k = 0; k < n && remaining > 0; k++) {
                    int i = (start + k) % n;
                    if (grants[i] < demands[i]) {
                        grants[i]++;
                        remaining--;
                    }
                }
                break;
            }
            for (int i = 0; i < n; i++) {
                if (grants[i] >= demands[i]) continue;
                int give = Math.min(each, demands[i] - grants[i]);
                grants[i] += give;
                remaining -= give;
            }
        }
        return grants;
    }

    /** Capacity of one battery in energy units: 8 units per second for five minutes. */
    public static final int BATTERY_CAPACITY = 2400;
    /** How much one battery charges or discharges per second. */
    public static final int BATTERY_RATE = 16;

    /** Result of {@link #balance}: grants per consumer and the change of each battery's charge. */
    public record Balance(int[] grants, int[] batteryDelta, int surplusLost) {}

    /**
     * One second of the network with storage. Generators first serve the consumers; a surplus charges the batteries
     * (fairly, each up to its rate and free capacity), a shortfall is drawn from them (fairly, up to rate and charge)
     * and then shared like supply. What no battery can take is lost. Conservation: supply + drawn = granted +
     * charged + lost, always.
     */
    public static Balance balance(int supply, int[] demands, int[] stored, int turn) {
        int total = 0;
        for (int demand : demands) total += demand;
        int[] delta = new int[stored.length];
        int effective = Math.max(0, supply);
        int lost = 0;
        if (effective >= total) {
            int surplus = effective - total;
            int[] room = new int[stored.length];
            for (int i = 0; i < stored.length; i++) room[i] = Math.min(BATTERY_RATE, Math.max(0, BATTERY_CAPACITY - stored[i]));
            int[] charged = share(surplus, room, turn);
            int taken = 0;
            for (int i = 0; i < stored.length; i++) {
                delta[i] = charged[i];
                taken += charged[i];
            }
            lost = surplus - taken;
            return new Balance(share(total, demands, turn), delta, lost);
        }
        int deficit = total - effective;
        int[] available = new int[stored.length];
        for (int i = 0; i < stored.length; i++) available[i] = Math.min(BATTERY_RATE, Math.max(0, stored[i]));
        int[] drawn = share(deficit, available, turn);
        int sum = 0;
        for (int i = 0; i < stored.length; i++) {
            delta[i] = -drawn[i];
            sum += drawn[i];
        }
        return new Balance(share(effective + sum, demands, turn), delta, 0);
    }
}
