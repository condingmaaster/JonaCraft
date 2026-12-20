package io.github.codingjona.jonacraft.combat.logic;

import java.util.HashMap;
import java.util.Map;

/**
 * Client-side bookkeeping of the synced mob reactions per entity id, without any Minecraft type so it can be
 * tested. Same rules as {@link PosePlayback}: an entry ends when its reaction has played out, and every entry also
 * has a hard expiry on the client tick counter so a lost message cannot leave a mob lying down.
 */
public final class ReactionPlayback {
    /** Extra client ticks an entry may live past its own duration before {@link #prune} removes it. */
    public static final int GRACE = 20;

    /** Render rotation of one mob: backwards tilt and sideways sway, both in degrees. */
    public record Pose(float downDegrees, float rollDegrees) {}

    record Entry(Reaction reaction, float start, int total, long created) {}

    private final Map<Integer, Entry> entries = new HashMap<>();

    /** Starts (or with NONE / no duration: stops) the reaction of entity {@code id}; {@code startAge} is its age now. */
    public void start(int id, Reaction reaction, int total, float startAge, long clientTick) {
        if (reaction == Reaction.NONE || total <= 0) {
            entries.remove(id);
            return;
        }
        Entry old = entries.get(id);
        if (old != null && old.reaction == reaction && startAge - old.start < old.total) {
            // the same reaction is still playing (the mob was hit again): keep the curve, only move its end
            int newTotal = (int) Math.ceil(Math.max(0f, startAge - old.start)) + total;
            entries.put(id, new Entry(reaction, old.start, Math.min(Math.max(old.total, newTotal), ReactionBook.MAX_TICKS),
                    old.created));
            return;
        }
        entries.put(id, new Entry(reaction, startAge, Math.min(total, ReactionBook.MAX_TICKS), clientTick));
    }

    /** The rotation of entity {@code id} at {@code age} (tickCount + partial tick), or null if none is running. */
    public Pose poseAt(int id, float age) {
        Entry e = entries.get(id);
        if (e == null) {
            return null;
        }
        float elapsed = Math.max(0f, age - e.start);
        if (elapsed >= e.total) {
            entries.remove(id);
            return null;
        }
        float down = e.reaction.renderDown() ? ReactionPose.knockdownAngle(elapsed, e.total) : 0f;
        return new Pose(down, ReactionPose.swayRoll(e.reaction, elapsed, e.total));
    }

    /** Hard expiry, called once per client tick with a monotonic counter. */
    public void prune(long clientTick) {
        entries.values().removeIf(e -> clientTick - e.created > e.total + GRACE);
    }

    public boolean has(int id) {
        return entries.containsKey(id);
    }

    public int size() {
        return entries.size();
    }

    public void clear() {
        entries.clear();
    }
}
