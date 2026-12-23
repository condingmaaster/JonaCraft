package io.github.codingjona.jonacraft.ascension.logic;

/**
 * Levels and bonuses as pure arithmetic. Reaching level n takes a total of {@code 25 n (n + 1)} experience, up to
 * {@link #MAX_LEVEL}: level 5 at 750, 10 at 2750, 20 at 10500. Bonuses are small and linear, so a maxed skill is a
 * clear but not game-breaking edge: +30 % mining speed, +20 % melee damage, +40 % chance of one extra crop.
 */
public final class SkillCurve {
    public static final int MAX_LEVEL = 20;
    /** Experience is capped here, far above the last level, so a long game cannot overflow anything. */
    public static final int MAX_XP = 1_000_000;
    public static final double BREAK_SPEED_PER_LEVEL = 0.015;
    public static final double DAMAGE_PER_LEVEL = 0.01;
    public static final double EXTRA_CROP_CHANCE_PER_LEVEL = 0.02;
    public static final double SPEED_PER_LEVEL = 0.005;
    /** One experience point per this many centimetres run at a sprint (100 blocks). */
    public static final int SPRINT_CM_PER_XP = 10_000;

    private SkillCurve() {}

    /** Total experience at which {@code level} is reached (level 0 needs none). */
    public static int xpForLevel(int level) {
        int n = Math.max(0, Math.min(MAX_LEVEL, level));
        return 25 * n * (n + 1);
    }

    public static int levelFor(int xp) {
        int level = 0;
        while (level < MAX_LEVEL && xp >= xpForLevel(level + 1)) level++;
        return level;
    }

    /** Experience left to the next level, 0 at the maximum. */
    public static int xpToNext(int xp) {
        int level = levelFor(xp);
        return level >= MAX_LEVEL ? 0 : xpForLevel(level + 1) - xp;
    }

    /** Experience for breaking a block of this hardness; instant-break blocks and unbreakable ones give nothing. */
    public static int gatherXp(float hardness) {
        if (!(hardness >= 0.5f) || hardness > 100f) return 0;
        return Math.max(1, Math.min(10, Math.round(hardness)));
    }

    /** Experience for killing a hostile mob with this much health. */
    public static int combatXp(float maxHealth) {
        if (!(maxHealth > 0f)) return 0;
        return Math.max(1, Math.min(20, Math.round(maxHealth / 4f)));
    }

    public static final int FARM_XP = 3;

    public static double breakSpeedBonus(int level) { return BREAK_SPEED_PER_LEVEL * clamp(level); }

    public static double damageBonus(int level) { return DAMAGE_PER_LEVEL * clamp(level); }

    public static double speedBonus(int level) { return SPEED_PER_LEVEL * clamp(level); }

    /** Experience for a sprinted distance in centimetres (negative or absurd jumps give nothing). */
    public static int enduranceXp(long sprintedCm) {
        if (sprintedCm <= 0 || sprintedCm > 1_000_000L) return 0;
        return (int) (sprintedCm / SPRINT_CM_PER_XP);
    }

    public static double extraCropChance(int level) { return EXTRA_CROP_CHANCE_PER_LEVEL * clamp(level); }

    private static int clamp(int level) { return Math.max(0, Math.min(MAX_LEVEL, level)); }
}
