package io.github.codingjona.jonacraft.combat.logic;

import java.util.Locale;

/**
 * What a mob visibly and mechanically does after a move hit it. Priority knockdown &gt; stun &gt; stumble: a weaker
 * reaction never replaces a stronger one that is still running. Durations come from
 * {@code jonacraft_combat/moves.properties} ({@code reaction.<id>.ticks}), see {@link MoveCatalog#reactionTicks}.
 *
 * <p>The flags say which goal-selector controls the server disables while the reaction runs; the server applies
 * them without {@code setNoAi} (which would be saved to the entity's NBT).
 */
public enum Reaction {
    NONE(0, false, false, false),
    /** Staggered and turned away: cannot look (so it cannot turn back) and does not walk, attacks are cancelled. */
    STUMBLE(1, true, true, false),
    /** Dazed: cannot move, look, jump or attack. */
    STUN(2, true, true, true),
    /** On the ground: like stun, plus the client lays the model down. */
    KNOCKDOWN(3, true, true, true);

    private final int priority;
    private final boolean noMove;
    private final boolean noLook;
    private final boolean noJump;

    Reaction(int priority, boolean noMove, boolean noLook, boolean noJump) {
        this.priority = priority;
        this.noMove = noMove;
        this.noLook = noLook;
        this.noJump = noJump;
    }

    public int priority() {
        return priority;
    }

    public boolean disablesMove() {
        return noMove;
    }

    public boolean disablesLook() {
        return noLook;
    }

    public boolean disablesJump() {
        return noJump;
    }

    /** True if the client lays the model down. */
    public boolean renderDown() {
        return this == KNOCKDOWN;
    }

    /** Whether the mob's own melee blows are cancelled (every real reaction does). */
    public boolean cancelsAttacks() {
        return this != NONE;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Reaction byOrdinal(int ordinal) {
        Reaction[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : NONE;
    }

    /** Reaction by its lower-case id, {@link #NONE} for unknown or empty text. */
    public static Reaction byId(String id) {
        if (id != null) {
            for (Reaction r : values()) {
                if (r.id().equals(id.trim().toLowerCase(Locale.ROOT))) {
                    return r;
                }
            }
        }
        return NONE;
    }
}
