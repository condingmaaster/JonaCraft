package io.github.codingjona.jonacraft.furniture.logic;

/**
 * State a lamp item carries (the data component {@code jonacraft_furniture:lamp_charge}), free of Minecraft classes:
 * {@code fuel} in ticks of light, whether it burns, and {@code since}, the game time of the last charge (only
 * meaningful while lit). A lamp without oil that is not lit carries no component at all, see {@link #isBlank}.
 */
public record LampCharge(int fuel, boolean lit, long since) {
    public static final LampCharge EMPTY = new LampCharge(0, false, 0L);

    public LampCharge {
        fuel = LampFuel.clamp(fuel);
        // A lit lamp's clock is a game time, so never negative: a hand-edited value near Long.MIN_VALUE would make
        // "now - since" overflow and the lamp would never be charged.
        since = lit ? Math.max(0L, since) : 0L;
    }

    /** True for an unlit lamp without oil: it is stored as a plain lamp (no component), so it stacks. */
    public boolean isBlank() {
        return fuel == 0 && !lit;
    }

    public LampCharge withFuel(int newFuel) {
        return new LampCharge(newFuel, lit, since);
    }

    /** Lit now (the charge clock starts at {@code now}); a lamp without oil cannot be lit. */
    public LampCharge lit(long now) {
        return fuel > 0 ? new LampCharge(fuel, true, now) : this;
    }

    /** Put out: the oil is kept. The caller charges the last partial interval first, see {@link HeldLamp#stop}. */
    public LampCharge out() {
        return new LampCharge(fuel, false, 0L);
    }
}
