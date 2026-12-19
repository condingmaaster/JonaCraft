package io.github.codingjona.jonacraft.combat.logic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Bookkeeping of the running {@link Reaction} per entity, without any Minecraft type so it can be tested. The
 * server applies and removes the real effects (goal flags, speed modifier) around it and asks {@link #expired}
 * every tick, so a reaction can never outlive its end tick.
 */
public final class ReactionBook {
    /** Longest reaction a caller can book (ticks); anything longer is clamped. */
    public static final int MAX_TICKS = 200;

    public enum Outcome {
        /** Nothing was running: the effects must be applied. */
        STARTED,
        /** A weaker reaction was running: the effects must be re-applied for the new kind. */
        REPLACED,
        /** The same kind was running: only the end tick moved, effects stay. */
        EXTENDED,
        /** A stronger reaction is running (or the request was empty): nothing changed. */
        IGNORED
    }

    /** One running reaction: kind, start tick and the tick at which it is over. */
    public record Entry(Reaction reaction, long start, long until) {}

    private final Map<UUID, Entry> entries = new HashMap<>();

    public Outcome apply(UUID id, Reaction r, long now, int ticks) {
        if (r == Reaction.NONE || ticks <= 0) {
            return Outcome.IGNORED;
        }
        long until = now + Math.min(ticks, MAX_TICKS);
        Entry e = entries.get(id);
        if (e != null && e.until <= now) {
            e = null; // already over, only the sweep has not removed it yet
        }
        if (e == null) {
            entries.put(id, new Entry(r, now, until));
            return Outcome.STARTED;
        }
        if (e.reaction.priority() > r.priority()) {
            return Outcome.IGNORED;
        }
        if (e.reaction == r) {
            entries.put(id, new Entry(r, e.start, Math.max(e.until, until)));
            return Outcome.EXTENDED;
        }
        entries.put(id, new Entry(r, now, Math.max(e.until, until)));
        return Outcome.REPLACED;
    }

    /** The reaction in force at {@code now}, {@link Reaction#NONE} if none. */
    public Reaction current(UUID id, long now) {
        Entry e = entries.get(id);
        return e != null && e.until > now ? e.reaction : Reaction.NONE;
    }

    public Entry entry(UUID id) {
        return entries.get(id);
    }

    /** Ids whose reaction is over at {@code now}; they stay booked until {@link #remove}. */
    public List<UUID> expired(long now) {
        List<UUID> out = new ArrayList<>();
        for (Map.Entry<UUID, Entry> e : entries.entrySet()) {
            if (e.getValue().until <= now) {
                out.add(e.getKey());
            }
        }
        return out;
    }

    public List<UUID> ids() {
        return new ArrayList<>(entries.keySet());
    }

    public void remove(UUID id) {
        entries.remove(id);
    }

    public void clear() {
        entries.clear();
    }

    public int size() {
        return entries.size();
    }
}
