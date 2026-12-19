package io.github.codingjona.jonacraft.survival.logic;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The last meals of one player (docs/design/SURVIVAL.md section 2.3). Repeating a food lowers its value down to a
 * floor; a mixed diet makes the player Well fed (extra saturation). Neither ever makes food worse than the floor.
 */
public final class MealMemory {
    public enum Group {
        GRAIN, MEAT, FISH, PLANT, SWEET, MEAL, NONE;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Group byId(String id) {
            for (Group g : values()) {
                if (g.id().equals(id)) {
                    return g;
                }
            }
            return NONE;
        }
    }

    /**
     * One remembered meal. {@code prepared} foods count double for their group; {@code excluded} foods (raw meat,
     * spider eyes...) never count toward Well fed.
     */
    public record Meal(String id, Group group, boolean prepared, boolean excluded) {}

    /** Result of eating: the scaled values and why. */
    public record Scaled(int nutrition, float saturation, float multiplier, int repeats, boolean wellFed) {}

    public static final int MAX_CAPACITY = 32;
    private final Deque<Meal> meals = new ArrayDeque<>();

    public List<Meal> meals() {
        return new ArrayList<>(meals);
    }

    public void clear() {
        meals.clear();
    }

    /** How often this food is already remembered. */
    public int repeats(String id) {
        int k = 0;
        for (Meal m : meals) {
            if (m.id().equals(id)) {
                k++;
            }
        }
        return k;
    }

    public static float multiplier(int repeats, int floorPercent, int stepPercent) {
        float floor = Math.max(0.1f, Math.min(1f, floorPercent / 100f));
        return Math.max(floor, 1f - repeats * stepPercent / 100f);
    }

    /** Adds a meal, dropping the oldest beyond {@code capacity}. */
    public void record(Meal meal, int capacity) {
        meals.addLast(meal);
        int cap = Math.max(1, Math.min(MAX_CAPACITY, capacity));
        while (meals.size() > cap) {
            meals.removeFirst();
        }
    }

    /** Group score: one per group present, two if a prepared food of that group is present. Excluded meals skip. */
    public int groupScore() {
        Map<Group, Integer> score = new EnumMap<>(Group.class);
        for (Meal m : meals) {
            if (m.excluded() || m.group() == Group.NONE) {
                continue;
            }
            score.merge(m.group(), m.prepared() ? 2 : 1, Math::max);
        }
        int sum = 0;
        for (int v : score.values()) {
            sum += v;
        }
        return sum;
    }

    public boolean wellFed() {
        return groupScore() >= 3;
    }

    /**
     * Eats {@code meal}: computes the value from the memory before it, then remembers it. Well fed is judged with
     * the new meal included. Nutrition is rounded up, so the result is never below {@code floor x original}.
     */
    public Scaled eat(Meal meal, int nutrition, float saturation, SurvivalConfig cfg) {
        int k = repeats(meal.id());
        float m = multiplier(k, cfg.varietyFloorPercent(), cfg.varietyStepPercent());
        record(meal, cfg.mealMemory());
        boolean wellFed = wellFed() && !meal.excluded();
        int n = nutrition <= 0 ? nutrition : Math.max(1, (int) Math.ceil(nutrition * m - 1e-4f));
        float s = Math.max(0f, saturation) * m + (wellFed ? cfg.wellFedSaturation() : 0);
        return new Scaled(n, s, m, k, wellFed);
    }
}
