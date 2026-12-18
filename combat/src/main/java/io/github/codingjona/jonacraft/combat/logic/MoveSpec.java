package io.github.codingjona.jonacraft.combat.logic;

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
 */
public record MoveSpec(Move move, int windup, int active, int recovery, int cooldown, float cost, float damage,
        float multMin, float multMax, float knockback, int stagger, float reach, float exhaustion, String group) {

    public int total() {
        return windup + active + recovery;
    }
}
