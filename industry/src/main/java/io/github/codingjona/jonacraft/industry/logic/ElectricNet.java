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
}
