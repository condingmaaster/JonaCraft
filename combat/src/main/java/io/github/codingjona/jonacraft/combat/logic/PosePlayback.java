package io.github.codingjona.jonacraft.combat.logic;

import java.util.HashMap;
import java.util.Map;

/**
 * Client-side bookkeeping of the synced move per entity id, without any Minecraft type so it can be tested.
 * Lookups never drop an entry because of an odd time value (the first-person arm is rendered with age 0);
 * entries end when their move has played out, and every entry also has a hard expiry on the client tick
 * counter so a lost "NONE" message cannot leave a pose stuck.
 */
public final class PosePlayback {
    /** A charge pose is dropped this many ticks after it started (server timeout plus a margin). */
    public static final int CHARGE_LIMIT = CombatState.CHARGE_TIMEOUT + 20;
    /** Extra client ticks an entry may live past its own duration before {@link #prune} removes it. */
    public static final int GRACE = 20;

    /** start = entity age when the state arrived; total 0 = charging pose; created = client tick counter. */
    record Entry(Move move, float start, int total, long created) {}

    private final Map<Integer, Entry> entries = new HashMap<>();

    /** Starts (or with NONE / a move without animation: stops) the pose of entity {@code id}. */
    public void start(int id, Move move, int total, float startAge, long clientTick) {
        if (move == Move.NONE || !PoseLibrary.has(move)) {
            entries.remove(id);
            return;
        }
        entries.put(id, new Entry(move, startAge, total, clientTick));
    }

    /**
     * Pose offsets of entity {@code id} at {@code age} (entity tickCount + partial tick), or null. An age of 0 or
     * less is not a real time (vanilla renders the first-person arm with all animation inputs 0): null, entry kept.
     */
    public float[] poseAt(int id, float age) {
        Entry e = entries.get(id);
        if (e == null || age <= 0f) {
            return null;
        }
        float elapsed = Math.max(0f, age - e.start);
        if (e.total <= 0) {
            if (elapsed > CHARGE_LIMIT) {
                entries.remove(id);
                return null;
            }
            return PoseLibrary.sampleCharge(elapsed);
        }
        if (elapsed >= e.total) {
            entries.remove(id);
            return null;
        }
        return PoseLibrary.sample(e.move, elapsed / e.total);
    }

    /** Hard expiry, called once per client tick with a monotonic counter. */
    public void prune(long clientTick) {
        entries.values().removeIf(e -> clientTick - e.created > (e.total <= 0 ? CHARGE_LIMIT : e.total) + GRACE);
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
