package io.github.codingjona.jonacraft.industry.logic;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Immutable milling recipe table: one input item id maps to one output batch. */
public final class MillRecipes {
    /** One input item is consumed for {@code outputCount} output items after {@code workRequired} work units. */
    public record Recipe(String input, String output, int outputCount, int workRequired) {
        public Recipe {
            if (!MillState.isValidId(input) || !MillState.isValidId(output)) {
                throw new IllegalArgumentException("Invalid recipe id: " + input + " -> " + output);
            }
            if (outputCount < 1 || outputCount > MillState.MAX_STACK) {
                throw new IllegalArgumentException("Output count out of range: " + outputCount);
            }
            if (workRequired < 1 || workRequired > 100_000) {
                throw new IllegalArgumentException("Work out of range: " + workRequired);
            }
        }
    }

    private final Map<String, Recipe> byInput;

    public MillRecipes(List<Recipe> recipes) {
        Map<String, Recipe> map = new LinkedHashMap<>();
        for (Recipe recipe : recipes) {
            if (map.putIfAbsent(recipe.input(), recipe) != null) {
                throw new IllegalArgumentException("Duplicate mill recipe input: " + recipe.input());
            }
        }
        this.byInput = Collections.unmodifiableMap(map);
    }

    /** Built-in prototype recipes. 40 work units equal 40 ticks of rotation (two full cranks). */
    public static MillRecipes defaults() {
        return new MillRecipes(List.of(
                new Recipe("minecraft:raw_iron", IndustryIds.id(IndustryIds.IRON_CONCENTRATE), 2, 40),
                new Recipe("minecraft:bone", "minecraft:bone_meal", 4, 20)));
    }

    public Optional<Recipe> find(String inputId) {
        return inputId == null ? Optional.empty() : Optional.ofNullable(byInput.get(inputId));
    }

    public Collection<Recipe> all() { return byInput.values(); }
}
