package io.github.codingjona.jonacraft.combat.logic;

import java.util.Map;

/**
 * Tunable numbers of one move. Ticks are game ticks.
 *
 * @param windup     ticks from accepted request to the active phase (0 = active immediately)
 * @param active     ticks of the active phase (dodge: i-frames; grab: maximum hold)
 * @param recovery   ticks after the active phase in which no other move is accepted
 * @param cooldown   ticks after recovery before the same cooldown group may start again
 * @param cost       stamina spent when the request is accepted
 * @param damage     flat damage (kick, roundhouse, throw impact, takedown) or 0
 * @param multMin    damage multiplier on the attack damage at minimum charge / combo step multiplier
 * @param multMax    damage multiplier at full charge
 * @param knockback  knockback strength (argument of LivingEntity.knockback)
 * @param stagger    stagger ticks applied to the target
 * @param reach      maximum eye-to-box distance in blocks
 * @param exhaustion food exhaustion added to the player
 * @param group      cooldown group (moves in one group share the cooldown)
 * @param react      {@link Reaction} id the move causes on its target ("" = none); {@code stagger} is its duration
 * @param turn       degrees the target is turned away from the attacker (kick, roundhouse)
 * @param lift       upward speed: tackle launch, vertical launch speed of the hip throw
 * @param extras     further numbers of this move, data keys {@code <id>.x_<name>}
 */
public record MoveSpec(Move move, int windup, int active, int recovery, int cooldown, float cost, float damage,
        float multMin, float multMax, float knockback, int stagger, float reach, float exhaustion, String group,
        String react, float turn, float lift, Map<String, Float> extras) {

    /** Extra number {@code x_<name>} of this move, or {@code fallback} if the data file has none. */
    public float x(String name, float fallback) {
        Float v = extras.get(name);
        return v == null ? fallback : v;
    }

    /** The {@link Reaction} this move causes, {@link Reaction#NONE} if none. */
    public Reaction reaction() {
        return Reaction.byId(react);
    }

    public int total() {
        return windup + active + recovery;
    }
}
