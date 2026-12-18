package io.github.codingjona.jonacraft.wildlife;

/** Bounded needs, 0 (satisfied/calm) to 1 (critical). Immutable; invalid input is sanitized. */
public record Needs(float hunger, float thirst, float fatigue, float fear) {
    public enum Activity { IDLE, MOVING, FLEEING, RESTING, EATING, DRINKING }

    /** Longest elapsed span applied in one update; longer gaps are treated as unobserved time. */
    public static final long MAX_CATCH_UP_TICKS = 1200;
    /** Hunger/thirst are never pushed past this by a clamped catch-up alone. */
    public static final float CATCH_UP_CEILING = 0.85f;
    public static final Needs CALM = new Needs(0, 0, 0, 0);

    public Needs {
        hunger = unit(hunger);
        thirst = unit(thirst);
        fatigue = unit(fatigue);
        fear = unit(fear);
    }

    public static float unit(float value) {
        return value != value ? 0f : Math.max(0f, Math.min(1f, value));
    }

    public Needs update(SpeciesProfile species, Activity activity, long elapsedTicks) {
        boolean gap = elapsedTicks > MAX_CATCH_UP_TICKS;
        float t = Math.max(0, Math.min(elapsedTicks, MAX_CATCH_UP_TICKS));
        float h = hunger + t * (activity == Activity.EATING ? -species.eatRelief() : species.hungerRate());
        float w = thirst + t * (activity == Activity.DRINKING ? -species.drinkRelief() : species.thirstRate());
        float f = fatigue + t * switch (activity) {
            case RESTING -> -species.restRecoveryRate();
            case MOVING -> species.fatigueMovingRate();
            case FLEEING -> species.fatigueFleeingRate();
            default -> species.fatigueIdleRate();
        };
        if (gap) {
            h = Math.min(h, Math.max(hunger, CATCH_UP_CEILING));
            w = Math.min(w, Math.max(thirst, CATCH_UP_CEILING));
        }
        return new Needs(h, w, f, fear - t * species.fearDecayRate());
    }

    /** Fear rises to the observed threat level; it only falls through decay. */
    public Needs observeThreat(float threatLevel) {
        return new Needs(hunger, thirst, fatigue, Math.max(fear, unit(threatLevel)));
    }
}
