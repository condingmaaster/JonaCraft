package io.github.codingjona.jonacraft.combat.logic;

/** Outcome of a move request. {@link #OK} means accepted; everything else is a refusal with no side effect. */
public enum Reject {
    OK,
    DISABLED,
    BUSY,
    COOLDOWN,
    NO_STAMINA,
    WRONG_WEAPON,
    NO_TARGET,
    TOO_SHORT;

    public static Reject byOrdinal(int ordinal) {
        Reject[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : OK;
    }
}
