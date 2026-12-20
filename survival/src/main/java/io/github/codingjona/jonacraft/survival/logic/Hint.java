package io.github.codingjona.jonacraft.survival.logic;

import java.util.Locale;

/** One-time hints, one bit each in the persisted player state. Shown once per player, ever (until reset). */
public enum Hint {
    THIRSTY("You are thirsty. Sneak and use water with both hands empty, or drink a water bottle."),
    PARCHED("You are very thirsty and can no longer sprint."),
    DEHYDRATING("You are out of water. Dehydration will hurt you soon."),
    COLD("You are getting cold. Find shelter, light a campfire, wear leather."),
    VERY_COLD("You are very cold and move slower. Get to a fire or under a roof."),
    FREEZING("You are freezing. The cold will hurt you soon."),
    HOT("You are getting hot and thirsty faster. Find shade or water."),
    VERY_HOT("You are very hot and no longer heal naturally."),
    OVERHEATING("You are overheating. The heat will hurt you soon."),
    SALTY("Salt water. Fill a bottle and boil it on a lit campfire first."),
    MURKY("Murky water upsets your stomach a little. Boil it on a campfire to clean it."),
    TIRED("You are tired. Sit down, rest by a campfire or sleep in a bed."),
    REPEAT_FOOD("Eating the same food again feeds you less. A varied diet makes you Well fed.");

    public final String english;

    Hint(String english) {
        this.english = english;
    }

    public int bit() {
        return 1 << ordinal();
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String langKey() {
        return "hint.jonacraft_survival." + id();
    }

    public static int allBits() {
        return (1 << values().length) - 1;
    }
}
