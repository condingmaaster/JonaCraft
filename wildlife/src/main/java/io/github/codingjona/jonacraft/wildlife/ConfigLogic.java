package io.github.codingjona.jonacraft.wildlife;

import java.util.Properties;

/** Lenient switch parsing for the properties config: anything unreadable falls back to the safe default. */
public final class ConfigLogic {
    public static final String MONSTERS = "monsters.enabled";
    public static final String ZOMBIE = "monsters.zombie";
    public static final String SKELETON = "monsters.skeleton";
    public static final String HEARING = "monsters.hearing";
    public static final String ROAM = "monsters.roam";
    public static final String TACTICS = "monsters.tactics";
    public static final String TACTICS_ZOMBIE = "monsters.tactics.zombie";
    public static final String TACTICS_SKELETON = "monsters.tactics.skeleton";
    public static final String TACTICS_SPIDER = "monsters.tactics.spider";
    public static final String TACTICS_CREEPER = "monsters.tactics.creeper";
    public static final String TACTICS_PILLAGER = "monsters.tactics.pillager";
    public static final String TACTICS_VINDICATOR = "monsters.tactics.vindicator";
    public static final String TACTICS_WITCH = "monsters.tactics.witch";
    public static final String ENDERMAN = "monsters.enderman";
    public static final String DROWNED = "monsters.drowned";
    public static final String TACTICS_DROWNED = "monsters.tactics.drowned";
    public static final String GUARDIAN = "monsters.guardian";
    public static final String VILLAGERS = "villagers.enabled";
    public static final String VILLAGER_HEARING = "villagers.hearing";
    public static final String VILLAGER_HIDE = "villagers.hide";
    public static final String VILLAGER_GAIT = "villagers.gait";
    public static final String ANIMALS = "animals.enabled";
    public static final String ANIMAL_COW = "animals.cow";
    public static final String ANIMAL_SHEEP = "animals.sheep";
    public static final String ANIMAL_PIG = "animals.pig";
    public static final String ANIMAL_CHICKEN = "animals.chicken";
    public static final String ANIMAL_WARINESS = "animals.wariness";
    public static final String ANIMAL_DRINK = "animals.water";
    public static final String ANIMAL_SLEEP = "animals.sleep";
    public static final String DEER_WATER = "deer.water";
    public static final String DEER_SLEEP = "deer.sleep";
    public static final String DEER_HOME = "deer.home";
    public static final String WOLF_WATER = "wolves.water";
    public static final String WOLF_SLEEP = "wolves.sleep";
    public static final String WOLF_HOME = "wolves.home";
    public static final String WATER = "water.enabled";
    public static final String WATER_COD = "water.cod";
    public static final String WATER_SALMON = "water.salmon";
    public static final String WATER_TROPICAL = "water.tropical_fish";
    public static final String WATER_PUFFER = "water.pufferfish";
    public static final String WATER_DOLPHIN = "water.dolphin";
    public static final String WATER_SQUID = "water.squid";
    public static final String WATER_GLOW_SQUID = "water.glow_squid";

    private ConfigLogic() {}

    public static boolean flag(String value, boolean fallback) {
        if (value == null) return fallback;
        return switch (value.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "true", "on", "yes", "1" -> true;
            case "false", "off", "no", "0" -> false;
            default -> fallback;
        };
    }

    /** A monster switch is on only when both the master switch and its own switch are on (default: on). */
    public static boolean monster(Properties properties, String key) {
        Properties p = properties == null ? new Properties() : properties;
        return flag(p.getProperty(MONSTERS), true) && flag(p.getProperty(key), true);
    }

    /** A tactic is on only when the monster master switch, the tactics master switch and its own switch are on. */
    public static boolean tactic(Properties properties, String key) {
        Properties p = properties == null ? new Properties() : properties;
        return monster(p, TACTICS) && flag(p.getProperty(key), true);
    }

    /** A farm-animal switch is on only when the animal master switch and its own switch are on (default: on). */
    public static boolean animal(Properties properties, String key) {
        Properties p = properties == null ? new Properties() : properties;
        return flag(p.getProperty(ANIMALS), true) && flag(p.getProperty(key), true);
    }

    /** A villager switch is on only when the villager master switch and its own switch are on (default: on). */
    public static boolean villager(Properties properties, String key) {
        Properties p = properties == null ? new Properties() : properties;
        return flag(p.getProperty(VILLAGERS), true) && flag(p.getProperty(key), true);
    }

    /** A water-mob switch is on only when the water master switch and its own switch are on (default: on). */
    public static boolean water(Properties properties, String key) {
        Properties p = properties == null ? new Properties() : properties;
        return flag(p.getProperty(WATER), true) && flag(p.getProperty(key), true);
    }

    public static String defaults() {
        return "# JonaCraft Wildlife (development prototype)\n"
                + "# Movement/positioning behaviour added to vanilla monsters. Damage, health and drops stay vanilla.\n"
                + MONSTERS + "=true\n" + ZOMBIE + "=true\n" + SKELETON + "=true\n"
                + "# Zombies and skeletons without a target walk to noises they hear (also through walls) and search there.\n"
                + HEARING + "=true\n"
                + "# Zombies without a target roam in legs with pauses, look around and loosely keep together\n"
                + "# (false: vanilla random stroll only).\n"
                + ROAM + "=true\n"
                + "# Combat tactics (positioning and timing only; false: the mob fights exactly as before).\n"
                + TACTICS + "=true\n" + TACTICS_ZOMBIE + "=true\n" + TACTICS_SKELETON + "=true\n"
                + TACTICS_SPIDER + "=true\n" + TACTICS_CREEPER + "=true\n"
                + "# Pillagers keep crossbow range and spread out, vindicators flank, witches keep distance and back off\n"
                + "# to recover. Raids, patrols, targeting, attacks and potions stay vanilla.\n"
                + TACTICS_PILLAGER + "=true\n" + TACTICS_VINDICATOR + "=true\n" + TACTICS_WITCH + "=true\n"
                + "# Endermen without a target turn towards noises and drift a few blocks closer; stare, teleport,\n"
                + "# block carrying and water behaviour stay vanilla.\n"
                + ENDERMAN + "=true\n"
                + "# Drowned without a target walk to noises (by day only noises in water while in water); trident drowned\n"
                + "# back off when a target comes within 4 blocks. Guardians (not elder guardians) without a target turn\n"
                + "# towards noises in water and drift closer, stopping 8 blocks short. Attacks, the laser, targeting and\n"
                + "# the day/night water logic stay vanilla.\n"
                + DROWNED + "=true\n" + TACTICS_DROWNED + "=true\n" + GUARDIAN + "=true\n"
                + "# Villagers (the vanilla brain is never replaced): look towards noises, hide indoors from nearby fights\n"
                + "# through the vanilla bell reaction, smoother walking while calm.\n"
                + VILLAGERS + "=true\n" + VILLAGER_HEARING + "=true\n" + VILLAGER_HIDE + "=true\n" + VILLAGER_GAIT + "=true\n"
                + "# Farm animals: herd cohesion, idle life and smooth walking instead of the aimless vanilla stroll.\n"
                + "# Breeding, tempting, following a parent, panic, leads, riding, eating grass, shearing, milking\n"
                + "# and eggs stay vanilla. false: the animal is completely vanilla (animals.cow covers mooshrooms).\n"
                + ANIMALS + "=true\n" + ANIMAL_COW + "=true\n" + ANIMAL_SHEEP + "=true\n" + ANIMAL_PIG + "=true\n"
                + ANIMAL_CHICKEN + "=true\n"
                + "# Step aside a couple of blocks when a player sprints straight at them (never a flight).\n"
                + ANIMAL_WARINESS + "=true\n"
                + "# Farm animals get thirsty slowly and walk to water only when it is reachable by a short complete\n"
                + "# path (never pressing against a fence), and sleep in place at night (woken by noise or a hit).\n"
                + ANIMAL_DRINK + "=true\n" + ANIMAL_SLEEP + "=true\n"
                + "# Deer: thirst leads the herd to water (searched in loaded chunks only, remembered and saved);\n"
                + "# daily rhythm with a midday doze and night sleep while one herd member keeps watch; a home range\n"
                + "# they drift back to after a flight. false: the earlier behaviour of that part.\n"
                + DEER_WATER + "=true\n" + DEER_SLEEP + "=true\n" + DEER_HOME + "=true\n"
                + "# Wild wolves: the same water search, more rest by day than by night, a home range.\n"
                + WOLF_WATER + "=true\n" + WOLF_SLEEP + "=true\n" + WOLF_HOME + "=true\n"
                + "# Fish swim in real schools (cohesion, spacing, alignment, turning together), keep off the surface\n"
                + "# and the shore, scatter briefly from a predator or a player swimming at them and regroup. Panic,\n"
                + "# fleeing players, buckets and despawning stay vanilla; far from players fish stay vanilla.\n"
                + "# Pufferfish only keep their distance from each other and drift slowly; puffing stays vanilla.\n"
                + WATER + "=true\n" + WATER_COD + "=true\n" + WATER_SALMON + "=true\n" + WATER_TROPICAL + "=true\n"
                + WATER_PUFFER + "=true\n"
                + "# Dolphins that strayed from the other dolphins around them swim back (breathing, treasure, swimming\n"
                + "# with players, jumps, item play stay vanilla). Squid and glow squid drift away from a close player or\n"
                + "# predator (ink and fleeing after a hit stay vanilla).\n"
                + WATER_DOLPHIN + "=true\n" + WATER_SQUID + "=true\n" + WATER_GLOW_SQUID + "=true\n"
                + "# Performance: unset values follow the profile in config/jonacraft/core.properties (performance 10,\n"
                + "# balanced 5, ultra 4; balanced without Core). Remove the # to fix a value; it then wins over the\n"
                + "# profile. Any whole number is clamped into its range; blank, auto or other text follows the profile.\n"
                + "# Ticks between school thinks of fish near a player, " + PerformanceTuning.MIN_FISH_THINK + "-"
                + PerformanceTuning.MAX_FISH_THINK + " (fish further away think half as often).\n"
                + "#" + PerformanceTuning.FISH_THINK_TICKS + "=5\n";
    }
}
