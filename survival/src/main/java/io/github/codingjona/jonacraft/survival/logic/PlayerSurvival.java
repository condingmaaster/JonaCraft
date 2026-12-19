package io.github.codingjona.jonacraft.survival.logic;

/**
 * Survival state of one player. Persisted fields are written with {@link #SCHEMA}; everything marked runtime is
 * rebuilt after a load. {@link #sanitize()} repairs any bad value (NaN, out of range, unknown hint bits).
 */
public final class PlayerSurvival {
    public static final int SCHEMA = 1;
    /** Wet for this many ticks after the last rain or water contact. */
    public static final int WET_TICKS = 600;

    // --- persisted ---
    public float thirst = ThirstRules.MAX;
    public float body;
    public int wetTicks;
    public float tiredness;
    public int hints;
    public int thirstDamageTimer;
    public int temperatureDamageTimer;
    public final MealMemory meals = new MealMemory();

    // --- runtime ---
    /** Vanilla food exhaustion since the last sample (thirst and rest both read it). */
    public float pendingExhaustion;
    public TemperatureModel.Zone zone = TemperatureModel.Zone.COMFORTABLE;
    public TemperatureModel.Breakdown lastBreakdown;
    public int heat;
    public int heatAge = Integer.MAX_VALUE / 2;
    public boolean regenBlocked;
    public boolean sprintBlocked;
    public boolean slowed;
    public boolean miningSlowed;
    public boolean wellFed;
    public long lastDrinkTick = Long.MIN_VALUE / 2;
    public long boilPos;
    public long boilStart = Long.MIN_VALUE / 2;
    public long boilLast = Long.MIN_VALUE / 2;
    public int lastSyncSignature = Integer.MIN_VALUE;

    public void sanitize() {
        thirst = ThirstRules.clamp(thirst);
        body = TemperatureModel.clamp(body);
        wetTicks = Math.max(0, Math.min(WET_TICKS, wetTicks));
        tiredness = Tiredness.clamp(tiredness);
        hints &= Hint.allBits();
        thirstDamageTimer = Math.max(0, Math.min(1200, thirstDamageTimer));
        temperatureDamageTimer = Math.max(0, Math.min(1200, temperatureDamageTimer));
        if (!Float.isFinite(pendingExhaustion) || pendingExhaustion < 0) {
            pendingExhaustion = 0;
        }
        zone = TemperatureModel.zone(body);
    }

    /**
     * Death: thirst full, comfortable, dry, rested, meal memory empty (like vanilla food after death). One-time
     * hints are kept, so a player is not taught the same thing twice.
     */
    public void resetOnDeath() {
        thirst = ThirstRules.MAX;
        body = 0;
        wetTicks = 0;
        tiredness = 0;
        thirstDamageTimer = 0;
        temperatureDamageTimer = 0;
        meals.clear();
        pendingExhaustion = 0;
        zone = TemperatureModel.Zone.COMFORTABLE;
        lastBreakdown = null;
        heatAge = Integer.MAX_VALUE / 2;
        regenBlocked = sprintBlocked = slowed = miningSlowed = wellFed = false;
        lastSyncSignature = Integer.MIN_VALUE;
    }

    /** Copy of the persisted fields (for respawn transfers and tests). */
    public void copyFrom(PlayerSurvival o) {
        thirst = o.thirst;
        body = o.body;
        wetTicks = o.wetTicks;
        tiredness = o.tiredness;
        hints = o.hints;
        thirstDamageTimer = o.thirstDamageTimer;
        temperatureDamageTimer = o.temperatureDamageTimer;
        meals.clear();
        for (MealMemory.Meal m : o.meals.meals()) {
            meals.record(m, MealMemory.MAX_CAPACITY);
        }
        sanitize();
    }
}
