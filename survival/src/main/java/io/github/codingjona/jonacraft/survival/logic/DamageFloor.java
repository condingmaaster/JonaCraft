package io.github.codingjona.jonacraft.survival.logic;

/**
 * The vanilla starvation rule, reused for dehydration, freezing and overheating. Vanilla {@code FoodData.tick} hurts
 * only if {@code health > 10 || difficulty == HARD || (health > 1 && difficulty == NORMAL)}; in Peaceful it never
 * hurts. So Easy stops at about 10 HP, Normal at about 1 HP, and only Hard can kill.
 */
public final class DamageFloor {
    private DamageFloor() {}

    public enum Difficulty { PEACEFUL, EASY, NORMAL, HARD }

    /** Whether one more hit is allowed at this health. {@code canKillOnHard=false} makes Hard behave like Normal. */
    public static boolean allows(Difficulty difficulty, float health, boolean canKillOnHard) {
        if (difficulty == Difficulty.PEACEFUL) {
            return false;
        }
        boolean hard = difficulty == Difficulty.HARD;
        boolean normalLike = difficulty == Difficulty.NORMAL || (hard && !canKillOnHard);
        return health > 10f || (hard && canKillOnHard) || (health > 1f && normalLike);
    }
}
