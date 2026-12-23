package io.github.codingjona.jonacraft.ascension.logic;

/** One player's experience per skill. Plain data; the server layer stores it with the player. */
public final class PlayerSkills {
    private final int[] xp = new int[Skill.values().length];

    public int xp(Skill skill) { return xp[skill.ordinal()]; }

    public int level(Skill skill) { return SkillCurve.levelFor(xp(skill)); }

    public void set(Skill skill, int value) {
        xp[skill.ordinal()] = Math.max(0, Math.min(SkillCurve.MAX_XP, value));
    }

    /** Adds experience (ignored when not positive); returns true if the skill reached a new level. */
    public boolean add(Skill skill, int amount) {
        if (amount <= 0) return false;
        int before = level(skill);
        set(skill, (int) Math.min(SkillCurve.MAX_XP, (long) xp(skill) + amount));
        return level(skill) > before;
    }

    public PlayerSkills copy() {
        PlayerSkills other = new PlayerSkills();
        System.arraycopy(xp, 0, other.xp, 0, xp.length);
        return other;
    }
}
