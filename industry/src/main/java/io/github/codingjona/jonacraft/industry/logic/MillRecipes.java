package io.github.codingjona.jonacraft.industry.logic;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.ToIntFunction;

/**
 * Immutable recipe table of a one-input machine: one input item id maps to one output batch and,
 * optionally, a by-product that appears with a fixed chance. In the game the table is built from the
 * datapack recipes of the world; {@link #defaults()} is the small built-in table used by tests and
 * published to Core.
 */
public final class MillRecipes {
    /** Chances are counted in thousandths. */
    public static final int ALWAYS = 1000;

    /**
     * One input item is consumed for {@code outputCount} output items after {@code workRequired} work
     * units. With a by-product, {@code extraCount} items of {@code extra} are added in
     * {@code extraPermille} of 1000 completions; without one, {@code extra} is "" and the rest is 0.
     */
    public record Recipe(String input, String output, int outputCount, int workRequired,
                         String extra, int extraCount, int extraPermille) {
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
            if (extra == null) extra = "";
            if (extra.isEmpty() || extraCount <= 0 || extraPermille <= 0) {
                extra = "";
                extraCount = 0;
                extraPermille = 0;
            } else if (!MillState.isValidId(extra) || extraCount > MillState.MAX_STACK || extraPermille > ALWAYS) {
                throw new IllegalArgumentException("Invalid by-product: " + extraCount + " x " + extra + " at " + extraPermille);
            }
        }

        public Recipe(String input, String output, int outputCount, int workRequired) {
            this(input, output, outputCount, workRequired, "", 0, 0);
        }

        public boolean hasExtra() { return extraCount > 0; }
    }

    private final Map<String, Recipe> byInput;
    private final ToIntFunction<String> stackLimits;

    /** A table for items that all stack to {@link MillState#MAX_STACK}. */
    public MillRecipes(List<Recipe> recipes) { this(recipes, id -> MillState.MAX_STACK); }

    /**
     * A table that knows how far each item stacks ({@code stackLimits}: item id to its largest stack; the
     * answer is clamped to 1..{@link MillState#MAX_STACK}). A recipe whose single output or by-product
     * batch is larger than that item's stack could never complete and is rejected here.
     */
    public MillRecipes(List<Recipe> recipes, ToIntFunction<String> stackLimits) {
        this.stackLimits = stackLimits;
        for (Recipe recipe : recipes) {
            String problem = oversized(recipe, stackLimits);
            if (problem != null) throw new IllegalArgumentException(problem);
        }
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

    /** Why a recipe cannot be used with these stack limits, or null when it fits. */
    public static String oversized(Recipe recipe, ToIntFunction<String> stackLimits) {
        int output = MillState.stackLimit(stackLimits, recipe.output());
        if (recipe.outputCount() > output) {
            return "a batch of " + recipe.outputCount() + " " + recipe.output() + " exceeds its stack size of " + output;
        }
        if (recipe.hasExtra()) {
            int extra = MillState.stackLimit(stackLimits, recipe.extra());
            if (recipe.extraCount() > extra) {
                return "a batch of " + recipe.extraCount() + " " + recipe.extra() + " exceeds its stack size of " + extra;
            }
        }
        return null;
    }

    /** Largest stack of an item in a slot of the machine, within 1..{@link MillState#MAX_STACK}. */
    public int maxStack(String id) { return MillState.stackLimit(stackLimits, id); }

    public Optional<Recipe> find(String inputId) {
        return inputId == null ? Optional.empty() : Optional.ofNullable(byInput.get(inputId));
    }

    public Collection<Recipe> all() { return byInput.values(); }

    public boolean isEmpty() { return byInput.isEmpty(); }
}
