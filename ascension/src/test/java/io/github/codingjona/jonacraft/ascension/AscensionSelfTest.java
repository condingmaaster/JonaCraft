package io.github.codingjona.jonacraft.ascension;

import io.github.codingjona.jonacraft.ascension.logic.PlayerSkills;
import io.github.codingjona.jonacraft.ascension.logic.Skill;
import io.github.codingjona.jonacraft.ascension.logic.SkillCurve;

import java.nio.file.Files;
import java.nio.file.Path;

/** Dependency-free checks of the skill arithmetic and the resource files (does not start Minecraft). */
public final class AscensionSelfTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        curve();
        skills();
        resources();
        System.out.println("AscensionSelfTest passed: " + checks + " checks");
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("check " + checks + " failed");
        checks++;
    }

    private static void curve() {
        check(SkillCurve.xpForLevel(0) == 0 && SkillCurve.xpForLevel(1) == 50 && SkillCurve.xpForLevel(5) == 750
                && SkillCurve.xpForLevel(10) == 2750 && SkillCurve.xpForLevel(20) == 10500);
        check(SkillCurve.xpForLevel(99) == SkillCurve.xpForLevel(SkillCurve.MAX_LEVEL));
        int last = -1;
        for (int xp = 0; xp <= 12_000; xp++) {
            int level = SkillCurve.levelFor(xp);
            check(level >= last && level >= 0 && level <= SkillCurve.MAX_LEVEL);
            check(xp >= SkillCurve.xpForLevel(level));
            if (level < SkillCurve.MAX_LEVEL) check(xp < SkillCurve.xpForLevel(level + 1) && SkillCurve.xpToNext(xp) > 0);
            else check(SkillCurve.xpToNext(xp) == 0);
            last = level;
        }
        check(SkillCurve.levelFor(Integer.MAX_VALUE) == SkillCurve.MAX_LEVEL);
        check(SkillCurve.gatherXp(0f) == 0 && SkillCurve.gatherXp(0.4f) == 0 && SkillCurve.gatherXp(-1f) == 0
                && SkillCurve.gatherXp(Float.NaN) == 0 && SkillCurve.gatherXp(2f) == 2 && SkillCurve.gatherXp(50f) == 10
                && SkillCurve.gatherXp(1000f) == 0);
        check(SkillCurve.combatXp(0f) == 0 && SkillCurve.combatXp(Float.NaN) == 0 && SkillCurve.combatXp(20f) == 5
                && SkillCurve.combatXp(1f) == 1 && SkillCurve.combatXp(1000f) == 20);
        check(Math.abs(SkillCurve.breakSpeedBonus(20) - 0.30) < 1e-9 && Math.abs(SkillCurve.damageBonus(20) - 0.20) < 1e-9
                && Math.abs(SkillCurve.extraCropChance(20) - 0.40) < 1e-9);
        check(SkillCurve.enduranceXp(0) == 0 && SkillCurve.enduranceXp(-5) == 0 && SkillCurve.enduranceXp(9_999) == 0
                && SkillCurve.enduranceXp(10_000) == 1 && SkillCurve.enduranceXp(35_000) == 3 && SkillCurve.enduranceXp(5_000_000) == 0);
        check(Math.abs(SkillCurve.speedBonus(20) - 0.10) < 1e-9 && SkillCurve.speedBonus(-1) == 0);
        check(SkillCurve.breakSpeedBonus(-3) == 0 && SkillCurve.breakSpeedBonus(500) == SkillCurve.breakSpeedBonus(20));
    }

    private static void skills() {
        PlayerSkills skills = new PlayerSkills();
        check(!skills.add(Skill.GATHERING, 49) && skills.level(Skill.GATHERING) == 0);
        check(skills.add(Skill.GATHERING, 1) && skills.level(Skill.GATHERING) == 1);
        check(!skills.add(Skill.GATHERING, 0) && !skills.add(Skill.GATHERING, -5) && skills.xp(Skill.GATHERING) == 50);
        check(skills.level(Skill.COMBAT) == 0 && skills.xp(Skill.FARMING) == 0);
        skills.add(Skill.COMBAT, Integer.MAX_VALUE);
        skills.add(Skill.COMBAT, Integer.MAX_VALUE);
        check(skills.xp(Skill.COMBAT) == SkillCurve.MAX_XP && skills.level(Skill.COMBAT) == SkillCurve.MAX_LEVEL);
        PlayerSkills copy = skills.copy();
        skills.set(Skill.GATHERING, -4);
        check(skills.xp(Skill.GATHERING) == 0 && copy.xp(Skill.GATHERING) == 50);
    }

    private static void resources() throws Exception {
        for (String lang : new String[] {"en_us", "de_de"}) {
            String text = Files.readString(Path.of("src/main/resources/assets/jonacraft_ascension/lang/" + lang + ".json"));
            for (Skill skill : Skill.values()) check(text.contains("skill.jonacraft_ascension." + skill.id()));
            check(text.contains("message.jonacraft_ascension.level_up") && text.contains("message.jonacraft_ascension.skill_line"));
        }
        String mod = Files.readString(Path.of("src/main/resources/fabric.mod.json"));
        check(mod.contains("\"id\": \"jonacraft_ascension\""));
    }
}
