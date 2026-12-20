package io.github.codingjona.jonacraft.wildlife;

/**
 * Deterministic utility selection for one animal. Holds only transient behavior state (current action,
 * timeout, retries, cooldowns); decisions depend solely on the inputs and that state.
 */
public final class UtilitySelector {
    public enum Status { RUNNING, COMPLETED, BLOCKED }
    public enum Reason { EMERGENCY, CONTINUE, SELECTED }
    public record Decision(WildlifeAction action, Spot target, float score, Reason reason) {}
    private record Option(WildlifeAction action, Spot target, float score) {}

    // Provisional tuning; revise through tests.
    public static final float IDLE_SCORE = 0.1f;
    public static final float MIN_NEED = 0.1f;
    public static final float SWITCH_PENALTY = 0.05f;
    public static final float SWITCH_MARGIN = 0.1f;
    public static final float MIN_RECALL_CONFIDENCE = 0.3f;
    public static final float TRAVEL_RANGE = 64f;
    public static final float TRAVEL_COST = 0.3f;
    public static final float UNCERTAINTY_COST = 0.1f;
    public static final float FAILED_TARGET_COST = 0.2f;
    // Below typical food/water importance so a failure record never evicts a known source first.
    public static final float FAILED_TARGET_IMPORTANCE = 0.3f;
    public static final float THREAT_COST = 0.8f;
    public static final float REST_MAX_THREAT = 0.2f;
    public static final float FLEE_MIN_DANGER = 0.2f;
    /**
     * While any threat is perceived at or above this level (fear or a seen threat, well below the flee threshold)
     * DRINK, REST/sleep and the walk to water are not chosen and are interrupted. The animal may stand alert
     * instead of fleeing when the danger is below its flee threshold.
     */
    public static final float NEEDS_THREAT_FLOOR = 0.2f;
    public static final float EMERGENCY_BASE = 0.6f;
    public static final float EMERGENCY_COURAGE = 0.3f;
    /** A herd member drinking nearby makes even slight thirst worth a drink (the herd drinks together). */
    public static final float SOCIAL_DRINK_GATE = 0.08f;
    public static final float SOCIAL_DRINK_BONUS = 0.25f;
    /** Thirst grows more urgent than hunger once it passes this level. */
    public static final float THIRST_URGENT = 0.4f;
    public static final float THIRST_URGENCY = 0.3f;
    /** A drink in progress keeps going until thirst is at this level (no flicker between water and pasture). */
    public static final float QUENCHED = 0.05f;
    public static final float DRINK_COMMIT = 0.15f;
    /** Weight of the daily rhythm's sleep drive in the rest utility. */
    public static final float SLEEP_DRIVE_WEIGHT = 0.5f;

    private static final WildlifeAction[] ACTIONS = WildlifeAction.values();
    private final SpeciesProfile species;
    private final Personality personality;
    private final int[] retries = new int[ACTIONS.length];
    private final long[] cooldownUntil = new long[ACTIONS.length];
    private WildlifeAction current = WildlifeAction.IDLE;
    private Spot target;
    private long startTick;
    private long switches;
    private long failures;

    public UtilitySelector(SpeciesProfile species, Personality personality) {
        if (species == null || personality == null) throw new IllegalArgumentException("profile");
        this.species = species;
        this.personality = personality;
        java.util.Arrays.fill(cooldownUntil, Long.MIN_VALUE);
    }

    /** status reports the controller's outcome for the current action since the previous decision. */
    public Decision decide(long now, Needs needs, PerceptionSnapshot seen, MemoryStore memory, Status status) {
        boolean held = true;
        if (current != WildlifeAction.IDLE) {
            boolean timedOut = now - startTick >= current.timeoutTicks();
            if (status == Status.COMPLETED) {
                retries[current.ordinal()] = 0;
                held = false;
            } else if (status == Status.BLOCKED || (timedOut && current.targeted())) {
                fail(now, memory);
                held = false;
            } else if (timedOut) {
                held = false;
            }
        }
        float danger = Math.max(needs.fear(), seen.threatLevel());
        if (danger >= EMERGENCY_BASE + EMERGENCY_COURAGE * personality.courage()) {
            if (!held || current != WildlifeAction.FLEE) adopt(WildlifeAction.FLEE, null, now);
            return new Decision(current, null, danger, Reason.EMERGENCY);
        }
        Option kept = held ? evaluate(current, target, true, now, needs, seen, memory) : null;
        if (kept != null && current == WildlifeAction.DRINK) {
            kept = new Option(kept.action(), kept.target(), kept.score() + DRINK_COMMIT);
        }
        Option best = null;
        float bestScore = 0f;
        for (WildlifeAction action : ACTIONS) {
            Option option = evaluate(action, null, false, now, needs, seen, memory);
            if (option == null) continue;
            float score = option.score() - (kept != null && action != current ? SWITCH_PENALTY : 0f);
            if (best == null || score > bestScore) {
                best = option;
                bestScore = score;
            }
        }
        if (kept != null && (best.action() == current || bestScore < kept.score() + SWITCH_MARGIN)) {
            if (target == null) target = kept.target();
            return new Decision(current, target, kept.score(), Reason.CONTINUE);
        }
        adopt(best.action(), best.target(), now);
        return new Decision(current, target, best.score(), Reason.SELECTED);
    }

    public WildlifeAction current() { return current; }
    public long switches() { return switches; }
    public long failures() { return failures; }
    public boolean onCooldown(WildlifeAction action, long now) { return now < cooldownUntil[action.ordinal()]; }

    private void adopt(WildlifeAction action, Spot spot, long now) {
        if (action != current) switches++;
        current = action;
        target = spot;
        startTick = now;
    }

    private void fail(long now, MemoryStore memory) {
        int i = current.ordinal();
        failures++;
        if (target != null) {
            memory.remember(new MemoryStore.Entry(MemoryStore.Type.FAILED_TARGET, now, 1f, FAILED_TARGET_IMPORTANCE,
                    target.x(), target.y(), target.z(), false), now);
        }
        if (++retries[i] > species.retryBudget()) {
            retries[i] = 0;
            cooldownUntil[i] = now + species.failureCooldownTicks();
        } else {
            cooldownUntil[i] = now + species.retryCooldownTicks();
        }
    }

    // Null when the action fails a feasibility gate. A pinned spot scores the held target instead of the cheapest.
    private Option evaluate(WildlifeAction action, Spot pinned, boolean held, long now, Needs needs,
                            PerceptionSnapshot seen, MemoryStore memory) {
        if (onCooldown(action, now)) return null;
        float threatCost = Math.max(needs.fear(), seen.threatLevel()) * (THREAT_COST - 0.4f * personality.courage());
        switch (action) {
            case FORAGE:
                return targeted(action, needs.hunger() * species.foodPreference()
                        * (1f + 0.2f * (personality.curiosity() - 0.5f)) - threatCost,
                        needs.hunger(), MIN_NEED, seen.food(), pinned, MemoryStore.Type.FOOD_LOCATION,
                        now, seen, memory);
            case DRINK:
                if (Math.max(needs.fear(), seen.threatLevel()) >= NEEDS_THREAT_FLOOR) return null;
                float thirst = needs.thirst();
                float gate = held ? QUENCHED : seen.socialDrink() ? SOCIAL_DRINK_GATE : MIN_NEED;
                float drink = thirst * species.waterPreference() + THIRST_URGENCY * Math.max(0f, thirst - THIRST_URGENT)
                        + (seen.socialDrink() ? SOCIAL_DRINK_BONUS : 0f) - threatCost;
                return targeted(action, drink, thirst, gate, seen.water(), pinned, MemoryStore.Type.WATER_LOCATION,
                        now, seen, memory);
            case REST:
                if (seen.sentinel() || !seen.safeRestSpot() || seen.threatLevel() >= REST_MAX_THREAT
                        || needs.fear() >= NEEDS_THREAT_FLOOR) {
                    return null;
                }
                float drive = seen.sleepDrive();
                if (needs.fatigue() < MIN_NEED && drive < RhythmLogic.SLEEP_DRIVE) return null;
                return new Option(action, null,
                        (needs.fatigue() + SLEEP_DRIVE_WEIGHT * drive) * species.restPreference() - threatCost);
            case FLEE:
                float danger = Math.max(needs.fear(), seen.threatLevel());
                if (danger < FLEE_MIN_DANGER) return null;
                return new Option(action, null, danger * species.fleePreference() * (1.5f - personality.courage()));
            default:
                return new Option(action, null, IDLE_SCORE);
        }
    }

    // Cheapest candidate among the visible spot and sufficiently confident memories; first wins on ties.
    private Option targeted(WildlifeAction action, float benefit, float need, float gate, Spot visible, Spot pinned,
                            MemoryStore.Type type, long now, PerceptionSnapshot seen, MemoryStore memory) {
        if (need < gate) return null;
        if (pinned != null) {
            float confidence = pinned.equals(visible) ? 1f
                    : memory.confidenceAt(type, pinned.x(), pinned.y(), pinned.z(), now);
            return new Option(action, pinned, benefit - cost(pinned, confidence, now, seen, memory));
        }
        Spot best = null;
        float bestCost = 0f;
        if (visible != null) {
            best = visible;
            bestCost = cost(visible, 1f, now, seen, memory);
        }
        for (MemoryStore.Entry e : memory.recall(type, now)) {
            float confidence = e.confidenceAt(now);
            if (confidence < MIN_RECALL_CONFIDENCE) continue;
            float cost = cost(e.spot(), confidence, now, seen, memory);
            if (best == null || cost < bestCost) {
                best = e.spot();
                bestCost = cost;
            }
        }
        return best == null ? null : new Option(action, best, benefit - bestCost);
    }

    private static float cost(Spot spot, float confidence, long now, PerceptionSnapshot seen, MemoryStore memory) {
        float travel = Math.min(1f, spot.distanceTo(seen.x(), seen.y(), seen.z()) / TRAVEL_RANGE) * TRAVEL_COST;
        float failed = memory.confidenceAt(MemoryStore.Type.FAILED_TARGET, spot.x(), spot.y(), spot.z(), now);
        return travel + (1f - confidence) * UNCERTAINTY_COST + failed * FAILED_TARGET_COST;
    }
}
