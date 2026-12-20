package io.github.codingjona.jonacraft.furniture.logic;

/**
 * Rules of the lamp carried in the hand, free of Minecraft classes so the self-test can run them.
 *
 * <p>Right-click into the air with the lamp in one hand ({@link #decide}): oil in the other hand fills (only a whole
 * bottle), otherwise a fire source in the other hand lights (needs oil, not under water), otherwise a lit lamp is put
 * out, otherwise a hint is shown. Burning ({@link #step}) is charged from the item's tick in steps of
 * {@link LampFuel#CHECK_INTERVAL}, only while the lamp is in a hand of its holder.
 */
public final class HeldLamp {
    /** What the other hand holds. */
    public enum Other { NOTHING, OIL, FIRE, SOMETHING_ELSE }

    /** What a right-click into the air does. */
    public enum Action { FILL, LIGHT, PUT_OUT, FULL, EMPTY, WET, ALREADY_LIT, DISABLED, HINT }

    private HeldLamp() {
    }

    public static Action decide(Other other, int fuel, boolean lit, boolean eyesUnderWater, boolean enabled) {
        if (!enabled) {
            return Action.DISABLED;
        }
        switch (other) {
            case OIL:
                return LampFuel.canFill(fuel) ? Action.FILL : Action.FULL;
            case FIRE:
                if (lit) {
                    return Action.ALREADY_LIT;
                }
                if (eyesUnderWater) {
                    return Action.WET;
                }
                return fuel > 0 ? Action.LIGHT : Action.EMPTY;
            default:
                return lit ? Action.PUT_OUT : Action.HINT;
        }
    }

    /** Whether the action changes the lamp or the other hand's item (so the client swings the arm). */
    public static boolean acts(Action action) {
        return action == Action.FILL || action == Action.LIGHT || action == Action.PUT_OUT;
    }

    /** Fill: one bottle if it all fits, otherwise unchanged. A lit lamp stays lit and keeps its clock. */
    public static LampCharge fill(LampCharge c) {
        return c.withFuel(LampFuel.fill(c.fuel()));
    }

    /** Putting out (by hand, water, another slot): charges the time since the last charge, at most one interval. */
    public static LampCharge stop(LampCharge c, long now) {
        if (!c.lit()) {
            return c;
        }
        if (stale(c, now)) {
            return c.out();
        }
        return new LampCharge(LampFuel.burn(c.fuel(), now, c.since()), false, 0L);
    }

    /**
     * One item tick of a lamp that is somewhere in its holder's inventory. {@code inHand}: main or off hand.
     * Returns the same instance when nothing changes (most ticks).
     */
    public static LampCharge step(LampCharge c, long now, boolean inHand, boolean eyesUnderWater, boolean enabled) {
        if (!c.lit()) {
            return c;
        }
        if (stale(c, now)) {
            // Not ticked for much longer than a step: it was somewhere nothing burns (chest, ground, cursor). That time
            // is never charged; the lamp is out and keeps its oil.
            return c.out();
        }
        if (!inHand || eyesUnderWater || !enabled) {
            return stop(c, now);
        }
        if (now - c.since() < LampFuel.CHECK_INTERVAL && now >= c.since()) {
            return c;
        }
        int fuel = LampFuel.burn(c.fuel(), now, c.since());
        if (!LampFuel.canBurn(fuel, false)) {
            return new LampCharge(fuel, false, 0L);
        }
        return new LampCharge(fuel, true, now);
    }

    /** More than two intervals since the last charge: the item was not ticked in a hand (or anywhere) meanwhile. */
    public static boolean stale(LampCharge c, long now) {
        return c.lit() && now >= c.since() && now - c.since() > 2L * LampFuel.CHECK_INTERVAL;
    }

    /** Visible bar of the item: 0..13 pixels, at least 1 while there is any oil. */
    public static int barWidth(int fuel) {
        int f = LampFuel.clamp(fuel);
        if (f == 0) {
            return 0;
        }
        return Math.max(1, Math.round(13.0f * f / LampFuel.CAPACITY));
    }

    /** Whole minutes of light left, rounded up (for the tooltip). */
    public static int minutesLeft(int fuel) {
        return (LampFuel.clamp(fuel) + 1199) / 1200;
    }
}
