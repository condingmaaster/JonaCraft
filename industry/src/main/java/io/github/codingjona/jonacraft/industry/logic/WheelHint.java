package io.github.codingjona.jonacraft.industry.logic;

/**
 * What a water wheel tells the player who right-clicks it: the one most useful next step. Pure decision from
 * the numbers of the wheel's own once-a-second evaluation, so a click never scans the world.
 */
public enum WheelHint {
    /** Something solid blocks a hub without a body: it cannot turn. */
    JAMMED,
    /** Source blocks stand in the ring and not enough flowing water does: still water does not count. */
    STILL_WATER,
    /** Fewer than {@link WaterWheelRule#MAX_SIDES} positions flow: more flowing water gives more power. */
    ADD_WATER,
    /** All counted positions flow: nothing to add. */
    FULL;

    /** Language key suffix. */
    public String key() { return name().toLowerCase(java.util.Locale.ROOT); }

    /**
     * @param flowing positions with flowing water found by the last evaluation
     * @param still positions holding water source blocks found by the same evaluation
     * @param blocked whether the evaluation found the wheel jammed
     */
    public static WheelHint decide(int flowing, int still, boolean blocked) {
        if (blocked) return JAMMED;
        if (flowing >= WaterWheelRule.MAX_SIDES) return FULL;
        return still > 0 ? STILL_WATER : ADD_WATER;
    }

    /** Positions that count towards the power: at most {@link WaterWheelRule#MAX_SIDES}. */
    public static int counted(int flowing) { return Math.max(0, Math.min(WaterWheelRule.MAX_SIDES, flowing)); }
}
