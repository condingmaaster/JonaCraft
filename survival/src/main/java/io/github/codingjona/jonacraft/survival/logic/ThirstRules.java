package io.github.codingjona.jonacraft.survival.logic;

/** Thirst numbers and pure rules (docs/design/SURVIVAL.md section 2.1). No Minecraft classes. */
public final class ThirstRules {
    private ThirstRules() {}

    public static final float MAX = 20f;
    /** One point per 2400 ticks (2 minutes) always, at 100 % drain. */
    public static final int BASE_TICKS_PER_POINT = 2400;
    /** Plus one point per 8.0 vanilla food exhaustion (vanilla: 4.0 = one food point). */
    public static final float EXHAUSTION_PER_POINT = 8f;
    /** At or below: no natural regeneration. */
    public static final float THIRSTY = 6f;
    /** At or below: no sprinting. */
    public static final float PARCHED = 2f;

    public static final int SOURCE_WATER = 2;
    public static final int FLOWING_WATER = 3;
    public static final int WATER_BOTTLE = 6;
    public static final int CAULDRON = 2;
    /** Ticks between two sips by hand. */
    public static final int DRINK_COOLDOWN = 20;

    /**
     * Thirst lost over {@code ticks} with {@code exhaustion} vanilla exhaustion in that time.
     * {@code heatMultiplier} is 1 when comfortable, 1.5 Hot, 2 Very hot and above.
     */
    public static float drain(int ticks, float exhaustion, int drainPercent, float heatMultiplier) {
        float base = Math.max(0, ticks) / (float) BASE_TICKS_PER_POINT;
        float work = Math.max(0f, exhaustion) / EXHAUSTION_PER_POINT;
        return (base + work) * (drainPercent / 100f) * Math.max(1f, heatMultiplier);
    }

    /** Peaceful refills like vanilla hunger: one point per 10 ticks. */
    public static float peacefulRefill(int ticks) {
        return Math.max(0, ticks) / 10f;
    }

    /** Points a sip of this quality gives; salt water cannot be drunk. */
    public static int drinkAmount(WaterQuality quality, int base) {
        return quality == WaterQuality.SALTY ? 0 : base;
    }

    /** A cauldron sip is allowed (and takes a level) only when it can give thirst: not full, not within the cooldown. */
    public static boolean cauldronGivesThirst(float thirst, long now, long lastDrinkTick) {
        return thirst < MAX && now - lastDrinkTick >= DRINK_COOLDOWN;
    }

    public static float clamp(float thirst) {
        if (!Float.isFinite(thirst)) {
            return MAX;
        }
        return Math.max(0f, Math.min(MAX, thirst));
    }

    /** Ticks from full to empty while idle and comfortable. */
    public static int idleTicksFullToEmpty(int drainPercent) {
        return Math.round(MAX * BASE_TICKS_PER_POINT * 100f / drainPercent);
    }
}
