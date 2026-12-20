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

    /** Replaces the needs (restored from a save or set by a debug command); values are sanitised by {@link Needs}. */
    public void override(Needs value) {
        if (value != null) needs = value;
    }

    /** Raises fear to at least {@code level} (woken by a loud noise, hurt while asleep). */
    public void startle(float level) {
        needs = needs.observeThreat(level);
    }

    /** Restores saved water records (already sanitised by {@link WaterSearch#decode}). */
    public void restoreWater(java.util.List<WaterSearch.Known> known, long now) {
        if (known == null) return;
        for (WaterSearch.Known k : known) {
            memory.remember(new MemoryStore.Entry(MemoryStore.Type.WATER_LOCATION, Math.min(k.tick(), now),
                    k.confidence(), WATER_MEMORY_IMPORTANCE, k.x(), k.y(), k.z(), true), now);
        }
    }

    /** Up to {@link WaterSearch#SAVED_CAP} water records, most confident first, for saving with the entity. */
    public java.util.List<WaterSearch.Known> knownWater(long now) {
        java.util.List<MemoryStore.Entry> all = memory.recall(MemoryStore.Type.WATER_LOCATION, now);
        all.sort((a, b) -> Float.compare(b.confidenceAt(now), a.confidenceAt(now)));
        java.util.List<WaterSearch.Known> out = new java.util.ArrayList<>();
        for (MemoryStore.Entry e : all) {
            if (out.size() >= WaterSearch.SAVED_CAP) break;
            out.add(new WaterSearch.Known(e.x(), e.y(), e.z(), e.tick(), e.confidence()));
        }
        return out;
    }

    /** The most confident remembered water spot the selector would still act on, or null. */
    public Spot bestWater(long now) {
        Spot best = null;
        float conf = 0f;
        for (MemoryStore.Entry e : memory.recall(MemoryStore.Type.WATER_LOCATION, now)) {
            float c = e.confidenceAt(now);
            // Same floor as the selector: a memory too faint to be chosen must not stop a fresh search either.
            if (c >= UtilitySelector.MIN_RECALL_CONFIDENCE && c > conf) {
                conf = c;
                best = e.spot();
            }
        }
        return best;
    }

    public int waterMemories(long now) { return memory.recall(MemoryStore.Type.WATER_LOCATION, now).size(); }

    /** Drops a water memory that turned out unreachable or dry. */
    public void forgetWater(Spot spot) {
        if (spot != null) memory.forget(MemoryStore.Type.WATER_LOCATION, spot.x(), spot.y(), spot.z());
    }

    public Needs needs() { return needs; }
    public Personality personality() { return personality; }
    public MemoryStore memory() { return memory; }
    public Decision decision() { return decision; }
    public long switches() { return selector.switches(); }
    public long failures() { return selector.failures(); }
    public long clockResets() { return clockResets; }
}
