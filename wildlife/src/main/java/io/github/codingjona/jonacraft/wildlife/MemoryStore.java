package io.github.codingjona.jonacraft.wildlife;

import java.util.ArrayList;
import java.util.List;

/** Bounded typed memory. Confidence decays with game time; iteration is durable first, then insertion order. */
public final class MemoryStore {
    public enum Type { FOOD_LOCATION, WATER_LOCATION, THREAT, PLAYER_INTERACTION, FAILED_TARGET }

    public static final int RECENT_CAP = 32;
    public static final int DURABLE_CAP = 16;
    public static final float FORGET_THRESHOLD = 0.05f;
    public static final long RECENT_HALF_LIFE_TICKS = 6000;
    public static final long DURABLE_HALF_LIFE_TICKS = 72000;

    public record Entry(Type type, long tick, float confidence, float importance, int x, int y, int z, boolean durable) {
        public Entry {
            if (type == null) throw new IllegalArgumentException("memory type");
            confidence = Needs.unit(confidence);
            importance = Needs.unit(importance);
        }

        public float confidenceAt(long now) {
            long age = now - tick;
            if (age <= 0) return confidence;
            double halfLives = (double) age / (durable ? DURABLE_HALF_LIFE_TICKS : RECENT_HALF_LIFE_TICKS);
            return (float) (confidence * StrictMath.pow(0.5, halfLives));
        }

        public boolean at(int px, int py, int pz) { return x == px && y == py && z == pz; }
        public Spot spot() { return new Spot(x, y, z); }
    }

    private final List<Entry> recent = new ArrayList<>();
    private final List<Entry> durable = new ArrayList<>();

    /** Adds or refreshes (same type and coordinates) a record, then evicts the least valuable beyond the cap. */
    public void remember(Entry entry, long now) {
        recent.removeIf(e -> e.type() == entry.type() && e.at(entry.x(), entry.y(), entry.z()));
        durable.removeIf(e -> e.type() == entry.type() && e.at(entry.x(), entry.y(), entry.z()));
        List<Entry> list = entry.durable() ? durable : recent;
        int cap = entry.durable() ? DURABLE_CAP : RECENT_CAP;
        list.add(entry);
        while (list.size() > cap) list.remove(leastValuable(list, now));
    }

    /** Drops records whose decayed confidence fell below the threshold. */
    public void forget(long now) {
        recent.removeIf(e -> e.confidenceAt(now) < FORGET_THRESHOLD);
        durable.removeIf(e -> e.confidenceAt(now) < FORGET_THRESHOLD);
    }

    /** Drops every record of this type at these coordinates (a source that turned out dry or unreachable). */
    public boolean forget(Type type, int x, int y, int z) {
        boolean a = recent.removeIf(e -> e.type() == type && e.at(x, y, z));
        boolean b = durable.removeIf(e -> e.type() == type && e.at(x, y, z));
        return a || b;
    }

    public List<Entry> recall(Type type, long now) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries()) {
            if (e.type() == type && e.confidenceAt(now) >= FORGET_THRESHOLD) out.add(e);
        }
        return out;
    }

    public float confidenceAt(Type type, int x, int y, int z, long now) {
        float best = 0f;
        for (Entry e : recall(type, now)) {
            if (e.at(x, y, z)) best = Math.max(best, e.confidenceAt(now));
        }
        return best;
    }

    public List<Entry> entries() {
        List<Entry> out = new ArrayList<>(durable);
        out.addAll(recent);
        return out;
    }

    public int recentCount() { return recent.size(); }
    public int durableCount() { return durable.size(); }

    // Lowest importance * decayed confidence; ties go to the older, then earlier inserted record.
    private static int leastValuable(List<Entry> list, long now) {
        int index = 0;
        for (int i = 1; i < list.size(); i++) {
            Entry e = list.get(i), worst = list.get(index);
            float value = e.importance() * e.confidenceAt(now), low = worst.importance() * worst.confidenceAt(now);
            if (value < low || (value == low && e.tick() < worst.tick())) index = i;
        }
        return index;
    }
}
