package io.github.codingjona.jonacraft.industry.logic;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.ArrayList;
import java.util.List;

/**
 * Authoritative state of one hand mill. Pure integer arithmetic, no Minecraft types, single-threaded:
 * the owning block entity calls it only on the server thread.
 *
 * <p>Slots: one input, one output, one by-product ("extra") and one vessel slot. A by-product is a bonus
 * that a recipe adds with a fixed chance; the roll is a pure function of the seed and the number of rolls
 * made so far, so a mill with the same seed and the same history always produces the same items. The vessel
 * slot holds what a recipe fills (glass bottles for the screw press); machines whose recipes use no vessel
 * never accept anything there.
 *
 * <p>Conservation: every completed operation removes exactly the recipe's input count (one for every mill
 * and saw recipe) and, with a vessel, one vessel, and adds exactly the recipe's output batch; by-products
 * are only ever added by a roll; nothing else creates or deletes items. Work pauses while the output batch
 * or a possible by-product batch would not fit, or while inputs or vessels are missing.
 *
 * <p>Invariants: counts are within 0..{@link #MAX_STACK}; an empty slot has id "" and count 0;
 * rotation is within 0..{@link #MAX_ROTATION}; progress is below the active recipe's work and is 0
 * without a processable input. One input item is consumed in the same step that inserts its output batch.
 */
public final class MillState {
    /**
     * 1: input, output, rotation, progress. 2: adds the by-product slot, seed and roll counter. 3: adds the
     * vessel slot.
     */
    public static final int SCHEMA_VERSION = 3;
    /** Most work steps one game tick may perform when a shaft delivers enough power. */
    public static final int MAX_SPEED = 4;
    /** Largest work a recipe may ask for. */
    public static final int MAX_WORK = 100_000;
    public static final int MAX_STACK = 64;
    /** Upper bound of stored rotation, in work units (one unit is spent per working tick). */
    public static final int MAX_ROTATION = 60;
    /** Rotation added by one crank interaction. */
    public static final int CRANK_ROTATION = 20;
    /** Rotation lost per tick while the mill spins without doing work. */
    public static final int IDLE_DECAY = 2;

    /** An item id with a count; {@link #EMPTY} has id "" and count 0. */
    public record Stack(String id, int count) {
        public static final Stack EMPTY = new Stack("", 0);
        public boolean isEmpty() { return count <= 0; }
    }

    private String inputId = "";
    private int inputCount;
    private String outputId = "";
    private int outputCount;
    private String extraId = "";
    private int extraCount;
    private String vesselId = "";
    private int vesselCount;
    private int seed;
    private int rolls;
    private int rotation;
    private int progress;

    public String inputId() { return inputId; }
    public int inputCount() { return inputCount; }
    public String outputId() { return outputId; }
    public int outputCount() { return outputCount; }
    public String extraId() { return extraId; }
    public int extraCount() { return extraCount; }
    public String vesselId() { return vesselId; }
    public int vesselCount() { return vesselCount; }
    public int seed() { return seed; }
    public int rolls() { return rolls; }
    public int rotation() { return rotation; }

    /** Sets the seed of the by-product rolls; the block entity derives it from its position once. */
    public void setSeed(int newSeed) { seed = newSeed; }

    /** Work steps per tick for a delivered power: one per full rotation unit, between 1 and {@link #MAX_SPEED}. */
    public static int speedFor(int power) {
        return Math.max(1, Math.min(MAX_SPEED, power / RotationIntake.POWER_PER_ROTATION));
    }

    /** Roll number {@code index} of a seed, within 0..999. Pure; the same arguments give the same roll. */
    public static int roll(int seed, int index) {
        long z = ((long) seed << 32) ^ (index & 0xFFFFFFFFL);
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= z >>> 31;
        return (int) Math.floorMod(z, 1000L);
    }
    public int progress() { return progress; }

    /** Lower-case namespaced id such as {@code minecraft:raw_iron}; bounded length. */
    public static boolean isValidId(String id) {
        if (id == null || id.length() > 128) return false;
        int colon = id.indexOf(':');
        if (colon <= 0 || colon == id.length() - 1 || id.indexOf(':', colon + 1) >= 0) return false;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (i == colon) continue;
            boolean common = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.';
            if (!common && !(c == '/' && i > colon)) return false;
        }
        return true;
    }

    /**
     * Inserts up to {@code count} items; only items with a recipe are accepted and only into an empty
     * or matching input slot. Returns how many were accepted; the caller keeps the remainder.
     */
    public int insert(String id, int count, MillRecipes recipes) {
        if (count <= 0 || recipes.find(id).isEmpty()) return 0;
        if (inputCount > 0 && !inputId.equals(id)) return 0;
        int accepted = Math.min(count, recipes.maxStack(id) - inputCount);
        if (accepted <= 0) return 0;
        inputId = id;
        inputCount += accepted;
        return accepted;
    }

    /**
     * Inserts up to {@code count} vessels; only items that some recipe uses as its vessel are accepted, and
     * only into an empty or matching vessel slot, up to the item's stack size. Returns how many were accepted.
     */
    public int insertVessel(String id, int count, MillRecipes recipes) {
        if (count <= 0 || !recipes.isVessel(id)) return 0;
        if (vesselCount > 0 && !vesselId.equals(id)) return 0;
        int accepted = Math.min(count, recipes.maxStack(id) - vesselCount);
        if (accepted <= 0) return 0;
        vesselId = id;
        vesselCount += accepted;
        return accepted;
    }

    /** Removes and returns up to {@code max} vessels. */
    public Stack takeVessel(int max) {
        int taken = Math.min(Math.max(0, max), vesselCount);
        if (taken <= 0) return Stack.EMPTY;
        Stack stack = new Stack(vesselId, taken);
        vesselCount -= taken;
        if (vesselCount == 0) vesselId = "";
        return stack;
    }

    /** Power a machine with a minimum takes from what arrives: all of it, or nothing below the minimum. */
    public static int acceptedPower(int power, int minPower) {
        return power <= 0 || power < minPower ? 0 : power;
    }

    /**
     * Why the machine is or is not working right now. Item reasons come first (they need the player), then
     * rotation: {@code power} is the shaft power arriving, {@code minPower} the machine's minimum (0 for
     * machines that may be cranked). Stored rotation counts as running, so a press whose power just dropped
     * below its minimum finishes its stored turn before it reports {@link MachineStatus#TOO_SLOW}.
     */
    public MachineStatus status(MillRecipes recipes, int power, int minPower) {
        if (inputCount <= 0) return MachineStatus.NO_INPUT;
        MillRecipes.Recipe recipe = recipes.find(inputId).orElse(null);
        if (recipe == null) return MachineStatus.NO_RECIPE;
        if (inputCount < recipe.inputCount()) return MachineStatus.MORE_INPUT;
        if (recipe.needsVessel() && (vesselCount <= 0 || !vesselId.equals(recipe.vessel()))) return MachineStatus.NO_VESSEL;
        if (!canWork(recipes)) return MachineStatus.OUTPUT_FULL;
        if (rotation > 0 || acceptedPower(power, minPower) > 0) return MachineStatus.RUNNING;
        return power > 0 ? MachineStatus.TOO_SLOW : MachineStatus.NO_ROTATION;
    }

    /** How many input items one operation needs when the input slot holds fewer; 0 in every other case. */
    public int inputNeeded(MillRecipes recipes) {
        if (inputCount <= 0) return 0;
        MillRecipes.Recipe recipe = recipes.find(inputId).orElse(null);
        return recipe != null && inputCount < recipe.inputCount() ? recipe.inputCount() : 0;
    }

    /** Adds rotation up to the bound. Returns true when the stored rotation changed. */
    public boolean crank() {
        int next = Math.min(MAX_ROTATION, rotation + CRANK_ROTATION);
        boolean changed = next != rotation;
        rotation = next;
        return changed;
    }

    /**
     * Adds rotation delivered by a shaft, up to the same bound as cranking. Returns the units accepted;
     * the rest is not stored anywhere (a full mill simply does not take more).
     */
    public int addRotation(int units) {
        int accepted = Math.max(0, Math.min(units, MAX_ROTATION - rotation));
        rotation += accepted;
        return accepted;
    }

    /**
     * True when the current input has a recipe whose whole output batch fits the output slot. "Fits" means
     * within the output item's own stack size (16 for snowballs, 1 for unstackable items), so no slot ever
     * holds more than a legal stack; the machine pauses until something is taken out.
     */
    public boolean canWork(MillRecipes recipes) {
        if (inputCount <= 0) return false;
        MillRecipes.Recipe recipe = recipes.find(inputId).orElse(null);
        if (recipe == null || inputCount < recipe.inputCount()) return false;
        if (recipe.needsVessel() && (vesselCount <= 0 || !vesselId.equals(recipe.vessel()))) return false;
        if (outputCount > 0
                && !(outputId.equals(recipe.output())
                && outputCount + recipe.outputCount() <= recipes.maxStack(recipe.output()))) {
            return false;
        }
        // A by-product may or may not appear; the mill only starts when it would fit.
        return !recipe.hasExtra() || extraCount == 0
                || (extraId.equals(recipe.extra()) && extraCount + recipe.extraCount() <= recipes.maxStack(recipe.extra()));
    }

    /**
     * Advances one game tick. Without rotation nothing happens. With rotation the mill either spends one
     * unit on progress or, when it cannot work (no input, no recipe, output full), loses
     * {@link #IDLE_DECAY} units while keeping all items and the reached progress.
     * Returns true when any persistent value changed.
     */
    public boolean tick(MillRecipes recipes) {
        if (rotation <= 0) return false;
        if (!canWork(recipes)) {
            rotation = Math.max(0, rotation - IDLE_DECAY);
            return true;
        }
        MillRecipes.Recipe recipe = recipes.find(inputId).orElseThrow();
        rotation--;
        progress++;
        if (progress >= recipe.workRequired()) {
            // Atomic completion: capacity, input count and vessel were checked by canWork in this same call.
            inputCount -= recipe.inputCount();
            if (inputCount == 0) inputId = "";
            if (recipe.needsVessel()) {
                vesselCount--;
                if (vesselCount == 0) vesselId = "";
            }
            outputId = recipe.output();
            outputCount += recipe.outputCount();
            if (recipe.hasExtra()) {
                int rolled = roll(seed, rolls);
                rolls = (rolls + 1) & Integer.MAX_VALUE;
                if (rolled < recipe.extraPermille()) {
                    extraId = recipe.extra();
                    extraCount += recipe.extraCount();
                }
            }
            progress = 0;
        }
        return true;
    }

    /**
     * One game tick at a given speed: the first step is a normal {@link #tick}; further steps are taken
     * only while rotation is left and work can be done, so a faster mill never idles away rotation faster.
     */
    public boolean advance(MillRecipes recipes, int speed) {
        boolean changed = tick(recipes);
        for (int step = 1; step < Math.min(speed, MAX_SPEED) && rotation > 0 && canWork(recipes); step++) {
            changed |= tick(recipes);
        }
        return changed;
    }

    /** Removes and returns up to {@code max} items of the by-product stack. */
    public Stack takeExtra(int max) {
        int taken = Math.min(Math.max(0, max), extraCount);
        if (taken <= 0) return Stack.EMPTY;
        Stack stack = new Stack(extraId, taken);
        extraCount -= taken;
        if (extraCount == 0) extraId = "";
        return stack;
    }

    /**
     * Puts items back into the output ({@code extra} false) or by-product slot, for a caller that took
     * them and could not place them elsewhere (a hopper whose target was full, an aborted transfer).
     * Accepts only into an empty slot or onto the same item, up to the stack limit. Returns the count
     * accepted; the caller keeps the rest.
     */
    public int giveBack(boolean extra, String id, int count) { return giveBack(extra, id, count, MAX_STACK); }

    /** As {@link #giveBack(boolean, String, int)}, up to the item's own stack size {@code limit}. */
    public int giveBack(boolean extra, String id, int count, int limit) {
        if (count <= 0 || !isValidId(id)) return 0;
        int held = extra ? extraCount : outputCount;
        String heldId = extra ? extraId : outputId;
        if (held > 0 && !heldId.equals(id)) return 0;
        int accepted = Math.min(count, Math.max(1, Math.min(MAX_STACK, limit)) - held);
        if (accepted <= 0) return 0;
        if (extra) {
            extraId = id;
            extraCount += accepted;
        } else {
            outputId = id;
            outputCount += accepted;
        }
        return accepted;
    }

    /** Removes and returns the whole output stack. */
    public Stack takeOutput() { return takeOutput(MAX_STACK); }

    /** Removes and returns up to {@code max} items of the output stack; never more than are stored. */
    public Stack takeOutput(int max) {
        int taken = Math.min(Math.max(0, max), outputCount);
        if (taken <= 0) return Stack.EMPTY;
        Stack stack = new Stack(outputId, taken);
        outputCount -= taken;
        if (outputCount == 0) outputId = "";
        return stack;
    }

    /** Removes and returns the whole input stack; partial progress on it is discarded (no item is consumed). */
    public Stack takeInput() { return takeInput(MAX_STACK); }

    /**
     * Removes and returns up to {@code max} items of the input stack. Progress is kept while at least one
     * input item remains and is discarded (without consuming anything) when the slot becomes empty.
     */
    public Stack takeInput(int max) {
        int taken = Math.min(Math.max(0, max), inputCount);
        if (taken <= 0) return Stack.EMPTY;
        Stack stack = new Stack(inputId, taken);
        inputCount -= taken;
        if (inputCount == 0) {
            inputId = "";
            progress = 0;
        }
        return stack;
    }

    /** Progress of the current item in percent (0..99), 0 when nothing can be processed. */
    public int progressPercent(MillRecipes recipes) {
        MillRecipes.Recipe recipe = inputCount > 0 ? recipes.find(inputId).orElse(null) : null;
        return recipe == null ? 0 : (int) (100L * progress / recipe.workRequired());
    }

    /** Plain snapshot of the state; the block entity converts it to NBT. */
    public Map<String, Object> save() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("schema", SCHEMA_VERSION);
        map.put("inputId", inputId);
        map.put("inputCount", inputCount);
        map.put("outputId", outputId);
        map.put("outputCount", outputCount);
        map.put("extraId", extraId);
        map.put("extraCount", extraCount);
        map.put("vesselId", vesselId);
        map.put("vesselCount", vesselCount);
        map.put("seed", seed);
        map.put("rolls", rolls);
        map.put("rotation", rotation);
        map.put("progress", progress);
        return map;
    }

    /**
     * Rebuilds a state from untrusted persisted data of any schema version. Schema 1 data simply lacks the
     * by-product slot, the seed and the roll counter; they start empty (the block entity then assigns a
     * seed) and everything else is taken over unchanged, so older mills keep their contents. Anything invalid is reduced to a safe value and never
     * increased: negative, NaN or non-numeric counts become 0, counts above the stack limit are clamped,
     * malformed ids or ids rejected by {@code knownItem} empty the slot, rotation and progress are clamped.
     */
    public static MillState load(Map<String, ?> data, MillRecipes recipes, Predicate<String> knownItem) {
        return load(data, recipes, knownItem, id -> MAX_STACK);
    }

    /**
     * As {@link #load(Map, MillRecipes, Predicate)}, with every slot also clamped to its item's own stack
     * size. What a slot held beyond that (possible in data saved before the limit existed) is not kept in
     * the state; {@link #overflow} reports it so the holder can hand it out instead of losing it.
     */
    public static MillState load(Map<String, ?> data, MillRecipes recipes, Predicate<String> knownItem,
                                 ToIntFunction<String> stackLimits) {
        MillState state = new MillState();
        if (data == null) return state;
        String in = string(data.get("inputId"));
        int inCount = clamp(data.get("inputCount"), MAX_STACK);
        if (inCount > 0 && isValidId(in) && knownItem.test(in)) {
            state.inputId = in;
            state.inputCount = Math.min(inCount, stackLimit(stackLimits, in));
        }
        String out = string(data.get("outputId"));
        int outCount = clamp(data.get("outputCount"), MAX_STACK);
        if (outCount > 0 && isValidId(out) && knownItem.test(out)) {
            state.outputId = out;
            state.outputCount = Math.min(outCount, stackLimit(stackLimits, out));
        }
        String extra = string(data.get("extraId"));
        int extraCount = clamp(data.get("extraCount"), MAX_STACK);
        if (extraCount > 0 && isValidId(extra) && knownItem.test(extra)) {
            state.extraId = extra;
            state.extraCount = Math.min(extraCount, stackLimit(stackLimits, extra));
        }
        // Schema 2 and older have no vessel slot: it starts empty.
        String vessel = string(data.get("vesselId"));
        int vesselCount = clamp(data.get("vesselCount"), MAX_STACK);
        if (vesselCount > 0 && isValidId(vessel) && knownItem.test(vessel)) {
            state.vesselId = vessel;
            state.vesselCount = Math.min(vesselCount, stackLimit(stackLimits, vessel));
        }
        state.seed = whole(data.get("seed"));
        state.rolls = whole(data.get("rolls")) & Integer.MAX_VALUE;
        state.rotation = clamp(data.get("rotation"), MAX_ROTATION);
        if (recipes == null) {
            // Recipes not known yet: keep the progress within what any recipe allows; settle() finishes the job.
            state.progress = state.inputCount > 0 ? clamp(data.get("progress"), MAX_WORK - 1) : 0;
        } else {
            MillRecipes.Recipe recipe = state.inputCount > 0 ? recipes.find(state.inputId).orElse(null) : null;
            state.progress = recipe == null ? 0 : clamp(data.get("progress"), recipe.workRequired() - 1);
        }
        return state;
    }

    /**
     * The items of valid, known slots in {@code data} that exceed their item's stack size and are therefore
     * left out by {@link #load(Map, MillRecipes, Predicate, ToIntFunction)}. Bounded like everything else:
     * a slot never counts for more than {@link #MAX_STACK}. Empty for data written with the limits.
     */
    public static List<Stack> overflow(Map<String, ?> data, Predicate<String> knownItem, ToIntFunction<String> stackLimits) {
        List<Stack> result = new ArrayList<>();
        if (data == null) return result;
        for (String slot : new String[]{"input", "output", "extra", "vessel"}) {
            String id = string(data.get(slot + "Id"));
            int count = clamp(data.get(slot + "Count"), MAX_STACK);
            if (count <= 0 || !isValidId(id) || !knownItem.test(id)) continue;
            int over = count - stackLimit(stackLimits, id);
            if (over > 0) result.add(new Stack(id, over));
        }
        return result;
    }

    /** An item's stack size from a lookup, forced into 1..{@link #MAX_STACK}. */
    public static int stackLimit(ToIntFunction<String> stackLimits, String id) {
        return Math.max(1, Math.min(MAX_STACK, stackLimits.applyAsInt(id)));
    }

    /**
     * Re-applies the progress bound against a recipe table, for a state that was loaded before the table
     * was known or whose table changed (datapack reload). Never raises anything.
     */
    public void settle(MillRecipes recipes) {
        MillRecipes.Recipe recipe = inputCount > 0 ? recipes.find(inputId).orElse(null) : null;
        progress = recipe == null ? 0 : Math.min(progress, recipe.workRequired() - 1);
    }

    private static String string(Object value) { return value instanceof String s ? s : ""; }

    /** Any finite number as an int (saturating); everything else is 0. */
    private static int whole(Object value) {
        if (!(value instanceof Number number)) return 0;
        double d = number.doubleValue();
        return Double.isNaN(d) ? 0 : (int) d;
    }

    private static int clamp(Object value, int max) {
        if (!(value instanceof Number number)) return 0;
        double d = number.doubleValue();
        if (Double.isNaN(d) || d <= 0) return 0;
        if (d >= max) return max;
        return (int) d;
    }
}
