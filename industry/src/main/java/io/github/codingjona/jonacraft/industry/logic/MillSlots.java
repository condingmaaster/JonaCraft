package io.github.codingjona.jonacraft.industry.logic;

/**
 * Translates container-style slot operations (look, remove, overwrite) into validated {@link MillState}
 * operations. Pure arithmetic, no Minecraft types. {@link MillState} stays the only place where items
 * are stored; nothing here can add an item that was not handed in or remove one without returning it.
 */
public final class MillSlots {
    public static final int INPUT = 0;
    public static final int OUTPUT = 1;
    /** By-product slot: take-only like the output. */
    public static final int EXTRA = 2;
    /**
     * Vessel slot (glass bottles for the screw press): filled like the input, from the top and the sides,
     * and emptied by hand. Machines whose recipes use no vessel never accept anything here and do not show it.
     */
    public static final int VESSEL = 3;
    public static final int SIZE = 4;

    public static final int DATA_PROGRESS = 0;
    public static final int DATA_WORK = 1;
    public static final int DATA_ROTATION = 2;
    public static final int DATA_MAX_ROTATION = 3;
    /** Power arriving through shafts, in power units per tick; supplied by the block entity. */
    public static final int DATA_POWER = 4;
    /** Work steps per tick the mill currently runs at; supplied by the block entity. */
    public static final int DATA_SPEED = 5;
    /** {@link MachineStatus#ordinal()} of the machine's current status; supplied by the block entity. */
    public static final int DATA_STATUS = 6;
    /** Shaft power the machine needs at least (0: any, cranking works); supplied by the block entity. */
    public static final int DATA_MIN_POWER = 7;
    /** Total power, machines and belts of the line the machine hangs on (see {@link StatusFacts}); from the block entity. */
    public static final int DATA_SUPPLY = 8;
    public static final int DATA_MACHINES = 9;
    public static final int DATA_BELTS = 10;
    /** Input items held, and what one operation needs while the input is short (else 0); from the block entity. */
    public static final int DATA_HAVE = 11;
    public static final int DATA_NEED_INPUT = 12;
    /** Power the line's belts cost in total; from the block entity. */
    public static final int DATA_BELT_COST = 13;
    /** Gear stage of the machine ({@link GearStage}) and its force (the power that its minimum is checked against). */
    public static final int DATA_GEAR = 14;
    public static final int DATA_FORCE = 15;
    public static final int DATA_COUNT = 16;
    /** Synced menu values travel as signed 16-bit numbers. */
    public static final int DATA_LIMIT = Short.MAX_VALUE;

    /**
     * Outcome of {@link #replace}: {@code rejected} items were offered but not stored and still belong to the
     * caller; {@code missing} counts items the caller claimed to have taken that the mill no longer held.
     */
    public record Result(MillState.Stack rejected, int missing) {
        public static final Result CLEAN = new Result(MillState.Stack.EMPTY, 0);
        public boolean clean() { return rejected.isEmpty() && missing == 0; }
    }

    /** Current content of a slot; {@link MillState.Stack#EMPTY} for an empty or unknown slot. */
    public static MillState.Stack view(MillState state, int slot) {
        if (slot == INPUT && state.inputCount() > 0) return new MillState.Stack(state.inputId(), state.inputCount());
        if (slot == OUTPUT && state.outputCount() > 0) return new MillState.Stack(state.outputId(), state.outputCount());
        if (slot == EXTRA && state.extraCount() > 0) return new MillState.Stack(state.extraId(), state.extraCount());
        if (slot == VESSEL && state.vesselCount() > 0) return new MillState.Stack(state.vesselId(), state.vesselCount());
        return MillState.Stack.EMPTY;
    }

    /**
     * How many items of {@code id} the slot would accept right now. Only the input slot accepts anything, and
     * only plain items (no custom components) that have a recipe and match what is already inside; likewise
     * the vessel slot for items that some recipe uses as its vessel.
     */
    public static int capacity(MillState state, int slot, String id, boolean plain, MillRecipes recipes) {
        if (slot == VESSEL) {
            if (!plain || !recipes.isVessel(id)) return 0;
            if (state.vesselCount() > 0 && !state.vesselId().equals(id)) return 0;
            return recipes.maxStack(id) - state.vesselCount();
        }
        if (slot != INPUT || !plain || recipes.find(id).isEmpty()) return 0;
        if (state.inputCount() > 0 && !state.inputId().equals(id)) return 0;
        return recipes.maxStack(id) - state.inputCount();
    }

    /** Removes up to {@code amount} items from a slot and returns exactly what was removed. */
    public static MillState.Stack remove(MillState state, int slot, int amount) {
        if (slot == INPUT) return state.takeInput(amount);
        if (slot == OUTPUT) return state.takeOutput(amount);
        if (slot == EXTRA) return state.takeExtra(amount);
        if (slot == VESSEL) return state.takeVessel(amount);
        return MillState.Stack.EMPTY;
    }

    /**
     * Container "overwrite" expressed as a difference: the caller last saw {@code seen} in the slot and now
     * wants it to hold {@code wanted}. Items the caller dropped from the slot (count went down, or the item
     * changed) are removed from the state, items it added are inserted through the normal insertion rules.
     * Working with the difference instead of the absolute count keeps the ledger balanced when the mill
     * processed items between the caller's look and its write.
     *
     * <p>The output slot never accepts items, so anything added there comes back as {@code rejected}.
     */
    public static Result replace(MillState state, int slot, MillState.Stack seen, MillState.Stack wanted,
                                 boolean plain, MillRecipes recipes) {
        MillState.Stack before = normalize(seen);
        MillState.Stack after = normalize(wanted);
        if (slot != INPUT && slot != OUTPUT && slot != EXTRA && slot != VESSEL) return new Result(after, before.count());
        boolean same = !before.isEmpty() && !after.isEmpty() && before.id().equals(after.id());
        int toRemove = before.isEmpty() ? 0 : same ? Math.max(0, before.count() - after.count()) : before.count();
        int toInsert = after.isEmpty() ? 0 : same ? Math.max(0, after.count() - before.count()) : after.count();

        int removed = 0;
        if (toRemove > 0 && view(state, slot).id().equals(before.id())) {
            removed = remove(state, slot, toRemove).count();
        }
        int accepted = 0;
        if (toInsert > 0 && capacity(state, slot, after.id(), plain, recipes) > 0) {
            accepted = slot == VESSEL ? state.insertVessel(after.id(), toInsert, recipes) : state.insert(after.id(), toInsert, recipes);
        }
        int rejected = toInsert - accepted;
        int missing = toRemove - removed;
        if (rejected == 0 && missing == 0) return Result.CLEAN;
        return new Result(rejected > 0 ? new MillState.Stack(after.id(), rejected) : MillState.Stack.EMPTY, missing);
    }

    /**
     * Returns items to the output or by-product slot they were taken from (see {@link MillState#giveBack}).
     * The input slot and unknown slots accept nothing this way. Returns the count accepted.
     */
    public static int giveBack(MillState state, int slot, String id, int count) {
        return giveBack(state, slot, id, count, MillState.MAX_STACK);
    }

    /** As {@link #giveBack(MillState, int, String, int)}, up to the item's own stack size {@code limit}. */
    public static int giveBack(MillState state, int slot, String id, int count, int limit) {
        if (slot != OUTPUT && slot != EXTRA) return 0;
        return state.giveBack(slot == EXTRA, id, count, limit);
    }

    /**
     * Slots a hopper or pipe may use on a face: everything but the bottom inserts (into the input or, for
     * vessels, the vessel slot), the bottom extracts. Vessels are never extracted: they are used up.
     */
    public static boolean canInsert(int slot, boolean bottomFace) { return (slot == INPUT || slot == VESSEL) && !bottomFace; }

    public static boolean canExtract(int slot, boolean bottomFace) {
        return bottomFace && (slot == OUTPUT || slot == EXTRA);
    }

    /**
     * Value of one synced menu field. Progress and work are halved together until the work fits the
     * 16-bit transport, which keeps their ratio; work is 0 while nothing can be processed.
     */
    public static int data(MillState state, int index, MillRecipes recipes) {
        if (index == DATA_ROTATION) return state.rotation();
        if (index == DATA_MAX_ROTATION) return MillState.MAX_ROTATION;
        if (index != DATA_PROGRESS && index != DATA_WORK) return 0;
        MillRecipes.Recipe recipe = state.inputCount() > 0 ? recipes.find(state.inputId()).orElse(null) : null;
        if (recipe == null) return 0;
        int work = recipe.workRequired();
        int progress = Math.min(state.progress(), work);
        while (work > DATA_LIMIT) {
            work >>= 1;
            progress >>= 1;
        }
        return index == DATA_WORK ? work : progress;
    }

    /** Pixels of a {@code width} wide bar to fill for {@code value} out of {@code max}; 0 for a non-positive max. */
    public static int scaled(int value, int max, int width) {
        if (max <= 0 || value <= 0 || width <= 0) return 0;
        return (int) Math.min(width, (long) value * width / max);
    }

    private static MillState.Stack normalize(MillState.Stack stack) {
        return stack == null || stack.isEmpty() || stack.id() == null ? MillState.Stack.EMPTY : stack;
    }

    private MillSlots() {}
}
