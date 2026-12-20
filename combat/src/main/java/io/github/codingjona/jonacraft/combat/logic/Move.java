package io.github.codingjona.jonacraft.combat.logic;

/**
 * Every move id. Phase moves run through the {@link CombatState} timeline; the combo steps and parry are
 * reactions to vanilla attacks / shield use and exist here so animation and sync share one id space.
 */
public enum Move {
    NONE(false),
    DODGE(true),
    KICK(true),
    ROUNDHOUSE(true),
    HEAVY(true),
    GRAB(true),
    THROW(true),
    TAKEDOWN(true),
    TACKLE(true),
    COMBO_1(false),
    COMBO_2(false),
    COMBO_3(false),
    JAB(false),
    CROSS(false),
    HOOK(false),
    PARRY(false);

    private final boolean phased;

    Move(boolean phased) {
        this.phased = phased;
    }

    /** True for moves with their own wind-up/active/recovery timeline in {@link CombatState}. */
    public boolean phased() {
        return phased;
    }

    /** Lower-case id used in config keys and the data file. */
    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static Move byOrdinal(int ordinal) {
        Move[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : NONE;
    }

    public static Move byId(String id) {
        for (Move m : values()) {
            if (m.id().equals(id)) {
                return m;
            }
        }
        return null;
    }
}
