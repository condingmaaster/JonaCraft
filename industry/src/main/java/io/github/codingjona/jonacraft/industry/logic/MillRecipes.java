package io.github.codingjona.jonacraft.industry.logic;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
     * {@code inputCount} input items are consumed together for {@code outputCount} output items after
     * {@code workRequired} work units. With a by-product, {@code extraCount} items of {@code extra} are added
     * in {@code extraPermille} of 1000 completions; without one, {@code extra} is "" and the rest is 0. With
     * a {@code vessel} (an item id such as a glass bottle), every completion also uses up one vessel from the
     * machine's vessel slot, the way a bottle is used up when honey is filled; without one it is "".
     */
    public record Recipe(String input, String output, int outputCount, int workRequired,
                         String extra, int extraCount, int extraPermille, int inputCount, String vessel) {
        public Recipe {
            if (!MillState.isValidId(input) || !MillState.isValidId(output)) {
                throw new IllegalArgumentException("Invalid recipe id: " + input + " -> " + output);
            }
            if (outputCount < 1 || outputCount > MillState.MAX_STACK) {
                throw new IllegalArgumentException("Output count out of range: " + outputCount);
            }
            if (inputCount < 1 || inputCount > MillState.MAX_STACK) {
                throw new IllegalArgumentException("Input count out of range: " + inputCount);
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
            if (vessel == null) vessel = "";
            if (!vessel.isEmpty() && (!MillState.isValidId(vessel) || vessel.equals(input))) {
                throw new IllegalArgumentException("Invalid vessel: " + vessel);
            }
        }

        /** One input item per completion and no vessel, as for every mill and saw recipe. */
        public Recipe(String input, String output, int outputCount, int workRequired,
                      String extra, int extraCount, int extraPermille) {
            this(input, output, outputCount, workRequired, extra, extraCount, extraPermille, 1, "");
        }

        public Recipe(String input, String output, int outputCount, int workRequired) {
            this(input, output, outputCount, workRequired, "", 0, 0);
        }

        public boolean hasExtra() { return extraCount > 0; }

        public boolean needsVessel() { return !vessel.isEmpty(); }
    }

    private final Map<String, Recipe> byInput;
    private final Set<String> vessels;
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
        Set<String> vesselIds = new HashSet<>();
        for (Recipe recipe : recipes) {
            if (map.putIfAbsent(recipe.input(), recipe) != null) {
                throw new IllegalArgumentException("Duplicate mill recipe input: " + recipe.input());
            }
            if (recipe.needsVessel()) vesselIds.add(recipe.vessel());
        }
        for (String vessel : vesselIds) {
            // One item is either something to process or a vessel, so a slot never has to guess.
            if (map.containsKey(vessel)) throw new IllegalArgumentException("Vessel is also an input: " + vessel);
        }
        this.byInput = Collections.unmodifiableMap(map);
        this.vessels = Collections.unmodifiableSet(vesselIds);
    }

    /** Built-in prototype recipes. 40 work units equal 40 ticks of rotation (two full cranks). */
    public static MillRecipes defaults() {
        return new MillRecipes(List.of(
                new Recipe("minecraft:raw_iron", IndustryIds.id(IndustryIds.IRON_CONCENTRATE), 2, 40),
                new Recipe("minecraft:bone", "minecraft:bone_meal", 4, 20)));
    }

    /**
     * Built-in stand-in for the screw press before a world is known (the press's menu asks it whether to
     * show the vessel slot): the shipped wheat seed recipe. Worlds use the datapack recipes.
     */
    public static MillRecipes pressingDefaults() {
        return new MillRecipes(List.of(new Recipe("minecraft:wheat_seeds", IndustryIds.id(IndustryIds.SEED_OIL), 1, 120,
                IndustryIds.id(IndustryIds.PRESS_CAKE), 1, ALWAYS, 4, "minecraft:glass_bottle")));
    }

    /** Why a recipe cannot be used with these stack limits, or null when it fits. */
    public static String oversized(Recipe recipe, ToIntFunction<String> stackLimits) {
        int input = MillState.stackLimit(stackLimits, recipe.input());
        if (recipe.inputCount() > input) {
            return "it needs " + recipe.inputCount() + " " + recipe.input() + " at once but they stack to " + input;
        }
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

    /** True when some recipe of this table uses {@code id} as its vessel. */
    public boolean isVessel(String id) { return id != null && vessels.contains(id); }

    /** True when the table has any recipe with a vessel, so its machine needs a vessel slot. */
    public boolean usesVessels() { return !vessels.isEmpty(); }

    public boolean isEmpty() { return byInput.isEmpty(); }
}
