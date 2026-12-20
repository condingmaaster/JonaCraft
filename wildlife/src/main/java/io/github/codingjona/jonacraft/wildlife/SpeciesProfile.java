package io.github.codingjona.jonacraft.wildlife;

/** Per-species tuning. Rates are need change per game tick; preferences scale utility. Provisional values. */
public record SpeciesProfile(
        String id,
        float hungerRate, float thirstRate,
        float fatigueMovingRate, float fatigueFleeingRate, float fatigueIdleRate, float restRecoveryRate,
        float fearDecayRate, float eatRelief, float drinkRelief,
        float foodPreference, float waterPreference, float restPreference, float fleePreference,
        int retryBudget, int retryCooldownTicks, int failureCooldownTicks) {

    public SpeciesProfile {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("species id");
        hungerRate = Needs.unit(hungerRate);
        thirstRate = Needs.unit(thirstRate);
        fatigueMovingRate = Needs.unit(fatigueMovingRate);
        fatigueFleeingRate = Needs.unit(fatigueFleeingRate);
        fatigueIdleRate = Needs.unit(fatigueIdleRate);
        restRecoveryRate = Needs.unit(restRecoveryRate);
        fearDecayRate = Needs.unit(fearDecayRate);
        eatRelief = Needs.unit(eatRelief);
        drinkRelief = Needs.unit(drinkRelief);
        foodPreference = preference(foodPreference);
        waterPreference = preference(waterPreference);
        restPreference = preference(restPreference);
        fleePreference = preference(fleePreference);
        retryBudget = Math.max(0, Math.min(8, retryBudget));
        retryCooldownTicks = Math.max(1, retryCooldownTicks);
        failureCooldownTicks = Math.max(retryCooldownTicks, failureCooldownTicks);
    }

    public static SpeciesProfile wolf() {
        return new SpeciesProfile("jonacraft:wolf",
                1f / 24000, 1f / 16000,
                1f / 6000, 1f / 3000, 1f / 60000, 1f / 2400,
                1f / 400, 1f / 100, 1f / 60,
                1.0f, 1.1f, 0.8f, 1.2f,
                2, 100, 1200);
    }

    /** Grazing herd animal: eats often and briefly, tires quickly when fleeing, flees readily. */
    public static SpeciesProfile deer() {
        return new SpeciesProfile("jonacraft:deer",
                1f / 12000, 1f / 18000,
                1f / 8000, 1f / 2500, 1f / 40000, 1f / 1800,
                1f / 300, 1f / 200, 1f / 80,
                1.1f, 1.0f, 0.8f, 1.5f,
                2, 100, 600);
    }

    private static float preference(float value) {
        return value != value ? 1f : Math.max(0f, Math.min(2f, value));
    }
}
