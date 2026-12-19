package io.github.codingjona.jonacraft.industry.logic;

/**
 * Settings of the creative test motor. Pure arithmetic. The block stores the setting index (0..4) in its
 * block state; the index maps to a power, and a right-click cycles through the settings.
 */
public final class CreativeMotorRule {
    /** Power per setting: 4, 8, 16, 32 and off. */
    private static final int[] POWERS = {4, 8, 16, 32, 0};
    public static final int SETTINGS = POWERS.length;
    /** The setting of a freshly placed motor: 8, what one good wheel gives. */
    public static final int DEFAULT = 1;

    /** Power of a setting; anything out of range is "off". */
    public static int power(int setting) {
        return setting >= 0 && setting < SETTINGS ? POWERS[setting] : 0;
    }

    /** The next setting, or the previous one when {@code backwards}; wraps around. */
    public static int cycle(int setting, boolean backwards) {
        int base = setting >= 0 && setting < SETTINGS ? setting : 0;
        return Math.floorMod(base + (backwards ? -1 : 1), SETTINGS);
    }

    private CreativeMotorRule() {}
}
