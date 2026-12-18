package io.github.codingjona.jonacraft.wildlife;

import io.github.codingjona.jonacraft.wildlife.UtilitySelector.Decision;
import io.github.codingjona.jonacraft.wildlife.UtilitySelector.Reason;
import io.github.codingjona.jonacraft.wildlife.UtilitySelector.Status;

/**
 * Transient per-individual state (needs, memory, selector) and its bookkeeping between decisions. Pure logic:
 * the adapter injects game time, the activity performed since the last decision, perception and outcome.
 * Not persisted; a new instance starts fresh.
 */
public final class AnimalMind {
    public static final float FOOD_MEMORY_IMPORTANCE = 0.6f;
    public static final float WATER_MEMORY_IMPORTANCE = 0.8f;

    private final SpeciesProfile species;
    private final Personality personality;
    private final MemoryStore memory = new MemoryStore();
    private UtilitySelector selector;
    private Needs needs;
    private Decision decision = new Decision(WildlifeAction.IDLE, null, 0f, Reason.SELECTED);
    private boolean started;
    private long lastTick;
    private long clockResets;

    public AnimalMind(SpeciesProfile species, Personality personality, Needs initial) {
        if (species == null || personality == null || initial == null) throw new IllegalArgumentException("mind");
        this.species = species;
        this.personality = personality;
        this.needs = initial;
        this.selector = new UtilitySelector(species, personality);
    }

    /** Applies the activity over the elapsed ticks, observes the threat, forgets stale memories and decides. */
    public Decision think(long now, Needs.Activity activity, PerceptionSnapshot seen, Status status) {
        if (started && now < lastTick) {
            // The selector assumes monotonic time: recreate it instead of reusing stale timeouts/cooldowns.
            selector = new UtilitySelector(species, personality);
            status = Status.RUNNING;
            clockResets++;
        }
        long elapsed = started ? AdapterMath.elapsedTicks(now, lastTick) : 0L;
        needs = needs.update(species, activity, elapsed).observeThreat(seen.threatLevel());
        memory.forget(now);
        decision = selector.decide(now, needs, seen, memory, status);
        lastTick = now;
        started = true;
        return decision;
    }

    public void rememberFood(Spot spot, long now) {
        memory.remember(new MemoryStore.Entry(MemoryStore.Type.FOOD_LOCATION, now, 1f, FOOD_MEMORY_IMPORTANCE,
                spot.x(), spot.y(), spot.z(), false), now);
    }

    public void rememberWater(Spot spot, long now) {
        memory.remember(new MemoryStore.Entry(MemoryStore.Type.WATER_LOCATION, now, 1f, WATER_MEMORY_IMPORTANCE,
                spot.x(), spot.y(), spot.z(), true), now);
    }

    public Needs needs() { return needs; }
    public Personality personality() { return personality; }
    public MemoryStore memory() { return memory; }
    public Decision decision() { return decision; }
    public long switches() { return selector.switches(); }
    public long failures() { return selector.failures(); }
    public long clockResets() { return clockResets; }
}
