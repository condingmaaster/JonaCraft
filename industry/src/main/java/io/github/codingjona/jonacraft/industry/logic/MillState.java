package io.github.codingjona.jonacraft.industry.logic;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Authoritative state of one hand mill. Pure integer arithmetic, no Minecraft types, single-threaded:
 * the owning block entity calls it only on the server thread.
 *
 * <p>Invariants: counts are within 0..{@link #MAX_STACK}; an empty slot has id "" and count 0;
 * rotation is within 0..{@link #MAX_ROTATION}; progress is below the active recipe's work and is 0
 * without a processable input. One input item is consumed in the same step that inserts its output batch.
 */
public final class MillState {
    public static final int SCHEMA_VERSION = 1;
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
    private int rotation;
    private int progress;

    public String inputId() { return inputId; }
    public int inputCount() { return inputCount; }
    public String outputId() { return outputId; }
    public int outputCount() { return outputCount; }
    public int rotation() { return rotation; }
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
        int accepted = Math.min(count, MAX_STACK - inputCount);
        if (accepted <= 0) return 0;
        inputId = id;
        inputCount += accepted;
        return accepted;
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

    /** True when the current input has a recipe whose whole output batch fits the output slot. */
    public boolean canWork(MillRecipes recipes) {
        if (inputCount <= 0) return false;
        MillRecipes.Recipe recipe = recipes.find(inputId).orElse(null);
        if (recipe == null) return false;
        if (outputCount == 0) return true;
        return outputId.equals(recipe.output()) && outputCount + recipe.outputCount() <= MAX_STACK;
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
            // Atomic completion: capacity was checked by canWork in this same call.
            inputCount--;
            if (inputCount == 0) inputId = "";
            outputId = recipe.output();
            outputCount += recipe.outputCount();
            progress = 0;
        }
        return true;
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
        map.put("rotation", rotation);
        map.put("progress", progress);
        return map;
    }

    /**
     * Rebuilds a state from untrusted persisted data. Anything invalid is reduced to a safe value and never
     * increased: negative, NaN or non-numeric counts become 0, counts above the stack limit are clamped,
     * malformed ids or ids rejected by {@code knownItem} empty the slot, rotation and progress are clamped.
     */
    public static MillState load(Map<String, ?> data, MillRecipes recipes, Predicate<String> knownItem) {
        MillState state = new MillState();
        if (data == null) return state;
        String in = string(data.get("inputId"));
        int inCount = clamp(data.get("inputCount"), MAX_STACK);
        if (inCount > 0 && isValidId(in) && knownItem.test(in)) {
            state.inputId = in;
            state.inputCount = inCount;
        }
        String out = string(data.get("outputId"));
        int outCount = clamp(data.get("outputCount"), MAX_STACK);
        if (outCount > 0 && isValidId(out) && knownItem.test(out)) {
            state.outputId = out;
            state.outputCount = outCount;
        }
        state.rotation = clamp(data.get("rotation"), MAX_ROTATION);
        MillRecipes.Recipe recipe = state.inputCount > 0 ? recipes.find(state.inputId).orElse(null) : null;
        state.progress = recipe == null ? 0 : clamp(data.get("progress"), recipe.workRequired() - 1);
        return state;
    }

    private static String string(Object value) { return value instanceof String s ? s : ""; }

    private static int clamp(Object value, int max) {
        if (!(value instanceof Number number)) return 0;
        double d = number.doubleValue();
        if (Double.isNaN(d) || d <= 0) return 0;
        if (d >= max) return max;
        return (int) d;
    }
}
