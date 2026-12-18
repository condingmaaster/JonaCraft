package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.IndustryIds;
import io.github.codingjona.jonacraft.industry.logic.MillRecipes;
import io.github.codingjona.jonacraft.industry.logic.MillState;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;

/** Dependency-free self-test: mill logic invariants and resource consistency. Never starts Minecraft. */
public final class IndustrySelfTest {
    private static int checks;
    private static final MillRecipes RECIPES = MillRecipes.defaults();
    private static final String RAW_IRON = "minecraft:raw_iron";
    private static final String CONCENTRATE = IndustryIds.id(IndustryIds.IRON_CONCENTRATE);
    private static final Predicate<String> ANY = id -> true;

    public static void main(String[] args) throws Exception {
        recipeTable();
        insertion();
        noProgressWithoutRotation();
        boundedRotationAndDecay();
        processingConservesItems();
        fullOutputPauses();
        extraction();
        determinismAndRandomizedConservation();
        saveLoadRoundTrip();
        sanitization();
        resources();
        System.out.println("IndustrySelfTest passed: " + checks + " checks");
    }

    // ---------------------------------------------------------------- logic

    private static void recipeTable() {
        MillRecipes.Recipe iron = RECIPES.find(RAW_IRON).orElseThrow();
        equal(CONCENTRATE, iron.output());
        equal(2, iron.outputCount());
        check(iron.workRequired() > 0);
        check(RECIPES.find("minecraft:dirt").isEmpty());
        check(RECIPES.find(null).isEmpty());
        throwsIae(() -> new MillRecipes.Recipe("bad id", CONCENTRATE, 1, 1));
        throwsIae(() -> new MillRecipes.Recipe(RAW_IRON, CONCENTRATE, 0, 1));
        throwsIae(() -> new MillRecipes.Recipe(RAW_IRON, CONCENTRATE, 65, 1));
        throwsIae(() -> new MillRecipes.Recipe(RAW_IRON, CONCENTRATE, 1, 0));
        throwsIae(() -> new MillRecipes(List.of(new MillRecipes.Recipe(RAW_IRON, CONCENTRATE, 1, 1),
                new MillRecipes.Recipe(RAW_IRON, CONCENTRATE, 2, 2))));
        check(MillState.isValidId("minecraft:raw_iron"));
        check(MillState.isValidId("a:b/c.d-e_1"));
        for (String bad : new String[]{null, "", "raw_iron", ":x", "x:", "a:b:c", "Minecraft:x", "a b:c", "a/b:c",
                "a:" + "x".repeat(200)}) {
            check(!MillState.isValidId(bad));
        }
    }

    private static void insertion() {
        MillState mill = new MillState();
        equal(0, mill.insert("minecraft:dirt", 5, RECIPES));
        equal(0, mill.insert(RAW_IRON, 0, RECIPES));
        equal(0, mill.insert(RAW_IRON, -3, RECIPES));
        equal(0, mill.inputCount());
        equal(10, mill.insert(RAW_IRON, 10, RECIPES));
        equal(0, mill.insert("minecraft:bone", 1, RECIPES)); // different material is refused
        equal(54, mill.insert(RAW_IRON, 64, RECIPES));       // only up to one stack
        equal(0, mill.insert(RAW_IRON, 1, RECIPES));
        equal(64, mill.inputCount());
        equal(RAW_IRON, mill.inputId());
    }

    private static void noProgressWithoutRotation() {
        MillState mill = new MillState();
        mill.insert(RAW_IRON, 3, RECIPES);
        Map<String, Object> before = mill.save();
        for (int i = 0; i < 1000; i++) check(!mill.tick(RECIPES));
        equal(before, mill.save());
        equal(0, mill.progress());
        equal(0, mill.outputCount());
    }

    private static void boundedRotationAndDecay() {
        MillState mill = new MillState();
        for (int i = 0; i < 100; i++) mill.crank();
        equal(MillState.MAX_ROTATION, mill.rotation());
        check(!mill.crank()); // already at the bound
        // Idle (no input): rotation decays to exactly zero, never negative, in bounded time.
        int ticks = 0;
        int previous = mill.rotation();
        while (mill.tick(RECIPES)) {
            check(mill.rotation() < previous && mill.rotation() >= 0);
            previous = mill.rotation();
            ticks++;
            if (ticks > 10_000) throw new AssertionError("rotation never decayed");
        }
        equal(0, mill.rotation());
        equal((MillState.MAX_ROTATION + MillState.IDLE_DECAY - 1) / MillState.IDLE_DECAY, ticks);
        equal(0, mill.progress());
        // Odd remainder also clamps to zero.
        MillState odd = MillState.load(Map.of("rotation", 3), RECIPES, ANY);
        odd.tick(RECIPES);
        odd.tick(RECIPES);
        equal(0, odd.rotation());
    }

    private static void processingConservesItems() {
        MillRecipes.Recipe iron = RECIPES.find(RAW_IRON).orElseThrow();
        MillState mill = new MillState();
        mill.insert(RAW_IRON, 5, RECIPES);
        int produced = 0;
        int workTicks = 0;
        for (int tick = 0; tick < 5_000 && mill.inputCount() > 0; tick++) {
            if (mill.rotation() == 0) mill.crank();
            int inBefore = mill.inputCount();
            int outBefore = mill.outputCount();
            int rotBefore = mill.rotation();
            int progressBefore = mill.progress();
            check(mill.tick(RECIPES));
            workTicks++;
            equal(rotBefore - 1, mill.rotation()); // work costs exactly one unit, never creates rotation
            if (mill.inputCount() != inBefore) {
                // Exactly one input becomes exactly one output batch in the same step.
                equal(inBefore - 1, mill.inputCount());
                equal(outBefore + iron.outputCount(), mill.outputCount());
                equal(0, mill.progress());
                equal(iron.workRequired() - 1, progressBefore);
                produced++;
            } else {
                equal(outBefore, mill.outputCount());
                equal(progressBefore + 1, mill.progress());
            }
        }
        equal(5, produced);
        equal(5 * iron.workRequired(), workTicks);
        equal(0, mill.inputCount());
        equal("", mill.inputId());
        equal(10, mill.outputCount());
        equal(CONCENTRATE, mill.outputId());
    }

    private static void fullOutputPauses() {
        MillRecipes.Recipe iron = RECIPES.find(RAW_IRON).orElseThrow();
        // 63 in the output: a batch of 2 does not fit, so nothing may be consumed.
        Map<String, Object> data = new HashMap<>();
        data.put("inputId", RAW_IRON);
        data.put("inputCount", 4);
        data.put("outputId", CONCENTRATE);
        data.put("outputCount", 63);
        data.put("progress", iron.workRequired() - 1);
        data.put("rotation", MillState.MAX_ROTATION);
        MillState mill = MillState.load(data, RECIPES, ANY);
        check(!mill.canWork(RECIPES));
        for (int i = 0; i < 500; i++) {
            mill.crank();
            mill.tick(RECIPES);
            equal(4, mill.inputCount());
            equal(63, mill.outputCount());
            equal(iron.workRequired() - 1, mill.progress()); // reached progress is kept while paused
        }
        // Foreign material in the output also blocks instead of being overwritten.
        MillState foreign = new MillState();
        foreign.insert("minecraft:bone", 2, RECIPES);
        runUntilIdle(foreign, 200);
        equal("minecraft:bone_meal", foreign.outputId());
        equal(8, foreign.outputCount());
        foreign.insert(RAW_IRON, 3, RECIPES);
        runUntilIdle(foreign, 200);
        equal(3, foreign.inputCount());
        equal(8, foreign.outputCount());
        equal("minecraft:bone_meal", foreign.outputId());
        // Emptying the output resumes work from the kept progress: one tick finishes the item.
        MillState.Stack taken = mill.takeOutput();
        equal(new MillState.Stack(CONCENTRATE, 63), taken);
        mill.crank();
        check(mill.tick(RECIPES));
        equal(3, mill.inputCount());
        equal(2, mill.outputCount());
        // Exactly full output (64) after production then blocks again.
        MillState exact = MillState.load(Map.of("inputId", RAW_IRON, "inputCount", 2,
                "outputId", CONCENTRATE, "outputCount", 62), RECIPES, ANY);
        runUntilIdle(exact, 500);
        equal(64, exact.outputCount());
        equal(1, exact.inputCount());
    }

    private static void extraction() {
        MillState mill = new MillState();
        equal(MillState.Stack.EMPTY, mill.takeOutput());
        equal(MillState.Stack.EMPTY, mill.takeInput());
        mill.insert(RAW_IRON, 7, RECIPES);
        mill.crank();
        for (int i = 0; i < 5; i++) mill.tick(RECIPES);
        equal(5, mill.progress());
        equal(new MillState.Stack(RAW_IRON, 7), mill.takeInput()); // nothing was consumed by partial progress
        equal(0, mill.progress());
        equal(0, mill.inputCount());
        equal(MillState.Stack.EMPTY, mill.takeInput()); // cannot be taken twice
        equal(0, mill.progressPercent(RECIPES));
    }

    /** Random operation sequences: identical seeds give identical states and the item ledger always balances. */
    private static void determinismAndRandomizedConservation() {
        for (long seed = 1; seed <= 20; seed++) {
            Map<String, Object> first = randomRun(seed);
            Map<String, Object> second = randomRun(seed);
            equal(first, second);
        }
        check(!randomRun(1).equals(randomRun(2)));
    }

    private static Map<String, Object> randomRun(long seed) {
        Random random = new Random(seed);
        MillState mill = new MillState();
        String[] inputs = {RAW_IRON, "minecraft:bone", "minecraft:dirt"};
        Map<String, Integer> inserted = new HashMap<>();
        Map<String, Integer> removed = new HashMap<>();
        for (int step = 0; step < 4_000; step++) {
            int action = random.nextInt(100);
            if (action < 6) {
                String id = inputs[random.nextInt(inputs.length)];
                inserted.merge(id, mill.insert(id, random.nextInt(40) - 2, RECIPES), Integer::sum);
            } else if (action < 16) {
                mill.crank();
            } else if (action < 18) {
                MillState.Stack stack = mill.takeOutput();
                if (!stack.isEmpty()) removed.merge(stack.id(), stack.count(), Integer::sum);
            } else if (action < 19) {
                MillState.Stack stack = mill.takeInput();
                if (!stack.isEmpty()) removed.merge(stack.id(), stack.count(), Integer::sum);
            } else if (action < 21) {
                mill = MillState.load(mill.save(), RECIPES, ANY); // reload in the middle of a job
            } else {
                mill.tick(RECIPES);
            }
            if (mill.inputCount() < 0 || mill.inputCount() > MillState.MAX_STACK || mill.outputCount() < 0
                    || mill.outputCount() > MillState.MAX_STACK || mill.rotation() < 0
                    || mill.rotation() > MillState.MAX_ROTATION || mill.progress() < 0) {
                throw new AssertionError("bounds violated at step " + step + ": " + mill.save());
            }
        }
        // Ledger: every inserted input is either still inside, was taken back, or became exactly one batch.
        Map<String, Integer> outputs = new HashMap<>(removed);
        if (mill.outputCount() > 0) outputs.merge(mill.outputId(), mill.outputCount(), Integer::sum);
        for (MillRecipes.Recipe recipe : RECIPES.all()) {
            int in = inserted.getOrDefault(recipe.input(), 0);
            int still = (mill.inputId().equals(recipe.input()) ? mill.inputCount() : 0)
                    + outputs.getOrDefault(recipe.input(), 0);
            int consumed = in - still;
            check(consumed >= 0);
            equal(consumed * recipe.outputCount(), outputs.getOrDefault(recipe.output(), 0));
        }
        equal(0, inserted.getOrDefault("minecraft:dirt", 0));
        Map<String, Object> result = new LinkedHashMap<>(mill.save());
        result.put("inserted", inserted.toString());
        result.put("removed", removed.toString());
        return result;
    }

    private static void saveLoadRoundTrip() {
        MillState mill = new MillState();
        equal(new MillState().save(), MillState.load(mill.save(), RECIPES, ANY).save());
        mill.insert(RAW_IRON, 9, RECIPES);
        mill.crank();
        mill.crank();
        mill.crank();
        for (int i = 0; i < 47; i++) mill.tick(RECIPES);
        Map<String, Object> saved = mill.save();
        equal(MillState.SCHEMA_VERSION, saved.get("schema"));
        equal(8, saved.get("inputCount"));
        equal(2, saved.get("outputCount"));
        equal(7, saved.get("progress"));
        MillState loaded = MillState.load(saved, RECIPES, ANY);
        equal(saved, loaded.save());
        // The block entity hands numbers back as doubles: must give the same state.
        Map<String, Object> asDoubles = new HashMap<>();
        saved.forEach((key, value) -> asDoubles.put(key, value instanceof Integer i ? (Object) i.doubleValue() : value));
        equal(saved, MillState.load(asDoubles, RECIPES, ANY).save());
        // Both copies continue identically.
        for (int i = 0; i < 100; i++) {
            equal(mill.tick(RECIPES), loaded.tick(RECIPES));
            equal(mill.save(), loaded.save());
        }
    }

    private static void sanitization() {
        Map<String, Object> empty = new MillState().save();
        equal(empty, MillState.load(null, RECIPES, ANY).save());
        equal(empty, MillState.load(Map.of(), RECIPES, ANY).save());
        Map<String, Object> junk = new HashMap<>();
        junk.put("inputId", RAW_IRON);
        junk.put("inputCount", -5);
        junk.put("outputId", CONCENTRATE);
        junk.put("outputCount", Double.NaN);
        junk.put("rotation", Double.NaN);
        junk.put("progress", -1);
        equal(empty, MillState.load(junk, RECIPES, ANY).save());

        junk.put("inputCount", 1_000_000);
        junk.put("outputCount", Double.POSITIVE_INFINITY);
        junk.put("rotation", Long.MAX_VALUE);
        junk.put("progress", Integer.MAX_VALUE);
        MillState clamped = MillState.load(junk, RECIPES, ANY);
        equal(MillState.MAX_STACK, clamped.inputCount());
        equal(MillState.MAX_STACK, clamped.outputCount());
        equal(MillState.MAX_ROTATION, clamped.rotation());
        equal(RECIPES.find(RAW_IRON).orElseThrow().workRequired() - 1, clamped.progress());
        // A clamped state stays within bounds and cannot overfill the output.
        runUntilIdle(clamped, 500);
        equal(MillState.MAX_STACK, clamped.outputCount());
        equal(MillState.MAX_STACK, clamped.inputCount());

        // Unknown or malformed ids empty the slot (count cannot survive without an item).
        Predicate<String> known = Set.of(RAW_IRON, CONCENTRATE, "minecraft:dirt")::contains;
        Map<String, Object> unknown = new HashMap<>();
        unknown.put("inputId", "removedmod:ore");
        unknown.put("inputCount", 12);
        unknown.put("outputId", "Not An Id");
        unknown.put("outputCount", 12);
        unknown.put("progress", 5);
        MillState cleaned = MillState.load(unknown, RECIPES, known);
        equal("", cleaned.inputId());
        equal(0, cleaned.inputCount());
        equal("", cleaned.outputId());
        equal(0, cleaned.outputCount());
        equal(0, cleaned.progress());
        // Known item without a recipe is kept (retrievable) but never processed and has no progress.
        Map<String, Object> noRecipe = new HashMap<>();
        noRecipe.put("inputId", "minecraft:dirt");
        noRecipe.put("inputCount", 3);
        noRecipe.put("progress", 9);
        noRecipe.put("rotation", 10);
        MillState inert = MillState.load(noRecipe, RECIPES, known);
        equal(3, inert.inputCount());
        equal(0, inert.progress());
        runUntilIdle(inert, 100);
        equal(new MillState.Stack("minecraft:dirt", 3), inert.takeInput());
        // Wrong types and id without count / count without id.
        Map<String, Object> types = new HashMap<>();
        types.put("inputId", 42);
        types.put("inputCount", "many");
        types.put("outputId", CONCENTRATE);
        types.put("outputCount", 0);
        types.put("rotation", "fast");
        equal(empty, MillState.load(types, RECIPES, ANY).save());
        Map<String, Object> countOnly = new HashMap<>();
        countOnly.put("inputCount", 5);
        countOnly.put("outputCount", 5);
        equal(empty, MillState.load(countOnly, RECIPES, ANY).save());
        // Fractions truncate downwards, never up.
        equal(2, MillState.load(Map.of("rotation", 2.9), RECIPES, ANY).rotation());
    }

    private static void runUntilIdle(MillState mill, int cranks) {
        for (int i = 0; i < cranks; i++) {
            mill.crank();
            int guard = 0;
            while (mill.tick(RECIPES)) {
                if (++guard > 10_000) throw new AssertionError("mill never became idle");
            }
        }
    }

    // ------------------------------------------------------------ resources

    private static final String ASSETS = "assets/" + IndustryIds.MOD_ID + "/";
    private static final String DATA = "data/" + IndustryIds.MOD_ID + "/";

    private static void resources() throws IOException {
        Map<String, Object> mod = object(json("fabric.mod.json"));
        equal(IndustryIds.MOD_ID, mod.get("id"));
        equal("MIT", mod.get("license"));
        check(object(mod.get("depends")).containsKey("jonacraft_core"));
        String entrypoint = (String) list(object(mod.get("entrypoints")).get("main")).get(0);
        check(exists(entrypoint.replace('.', '/') + ".class"));

        Map<String, Object> en = object(json(ASSETS + "lang/en_us.json"));
        Map<String, Object> de = object(json(ASSETS + "lang/de_de.json"));
        equal(en.keySet(), de.keySet());
        for (Object value : en.values()) check(value instanceof String s && !s.isBlank());
        for (Object value : de.values()) check(value instanceof String s && !s.isBlank());

        for (String block : IndustryIds.BLOCKS) {
            check(en.containsKey("block." + IndustryIds.MOD_ID + "." + block));
            Map<String, Object> variants = object(object(json(ASSETS + "blockstates/" + block + ".json")).get("variants"));
            check(!variants.isEmpty());
            for (Object variant : variants.values()) {
                model(modelPath((String) object(variant).get("model")));
            }
            model(ASSETS + "models/item/" + block + ".json");
            Map<String, Object> loot = object(json(DATA + "loot_table/blocks/" + block + ".json"));
            equal("minecraft:block", loot.get("type"));
            check(loot.toString().contains(IndustryIds.id(block)));
            Map<String, Object> recipe = object(json(DATA + "recipe/" + block + ".json"));
            equal(IndustryIds.id(block), object(recipe.get("result")).get("id"));
            shapedRecipe(recipe);
            Map<String, Object> tag = object(json("data/minecraft/tags/block/mineable/pickaxe.json"));
            check(list(tag.get("values")).contains(IndustryIds.id(block)));
            equal(Boolean.FALSE, tag.get("replace"));
        }
        for (String item : IndustryIds.ITEMS) {
            check(en.containsKey("item." + IndustryIds.MOD_ID + "." + item));
            model(ASSETS + "models/item/" + item + ".json");
        }
        for (String kind : new String[]{"smelting", "blasting"}) {
            Map<String, Object> recipe = object(json(DATA + "recipe/iron_ingot_from_" + kind + "_iron_concentrate.json"));
            equal("minecraft:" + kind, recipe.get("type"));
            equal(IndustryIds.id(IndustryIds.IRON_CONCENTRATE), object(recipe.get("ingredient")).get("item"));
            equal("minecraft:iron_ingot", object(recipe.get("result")).get("id"));
            check(((Number) recipe.get("cookingtime")).intValue() > 0);
        }
        // Every mill output owned by this mod is a registered item id; own inputs likewise.
        for (MillRecipes.Recipe recipe : RECIPES.all()) {
            for (String id : new String[]{recipe.input(), recipe.output()}) {
                if (id.startsWith(IndustryIds.MOD_ID + ":")) {
                    String path = id.substring(IndustryIds.MOD_ID.length() + 1);
                    check(IndustryIds.ITEMS.contains(path) || IndustryIds.BLOCKS.contains(path));
                }
            }
        }
        for (String key : new String[]{"status", "input_blocked", "empty"}) {
            check(en.containsKey("message." + IndustryIds.MOD_ID + ".hand_mill." + key));
        }
    }

    private static void shapedRecipe(Map<String, Object> recipe) {
        equal("minecraft:crafting_shaped", recipe.get("type"));
        List<Object> pattern = list(recipe.get("pattern"));
        Map<String, Object> key = object(recipe.get("key"));
        check(!pattern.isEmpty() && pattern.size() <= 3);
        int width = ((String) pattern.get(0)).length();
        for (Object row : pattern) {
            String text = (String) row;
            equal(width, text.length());
            check(width >= 1 && width <= 3);
            for (char c : text.toCharArray()) check(c == ' ' || key.containsKey(String.valueOf(c)));
        }
        for (Map.Entry<String, Object> entry : key.entrySet()) {
            check(String.join("", pattern.toArray(String[]::new)).contains(entry.getKey()));
            Map<String, Object> ingredient = object(entry.getValue());
            check(ingredient.containsKey("item") ^ ingredient.containsKey("tag"));
        }
    }

    private static String modelPath(String id) {
        int colon = id.indexOf(':');
        check(colon > 0);
        return "assets/" + id.substring(0, colon) + "/models/" + id.substring(colon + 1) + ".json";
    }

    /** Validates one of our models, following parents inside our namespace. Returns its texture variables. */
    private static Map<String, Object> model(String path) throws IOException {
        Map<String, Object> model = object(json(path));
        Map<String, Object> textures = new HashMap<>();
        Object parent = model.get("parent");
        if (parent instanceof String parentId && parentId.startsWith(IndustryIds.MOD_ID + ":")) {
            textures.putAll(model(modelPath(parentId)));
        } else {
            check(parent instanceof String p && p.startsWith("minecraft:"));
        }
        if (model.containsKey("textures")) textures.putAll(object(model.get("textures")));
        for (Object value : textures.values()) {
            String texture = (String) value;
            check(texture.startsWith(IndustryIds.MOD_ID + ":"));
            png16(ASSETS + "textures/" + texture.substring(IndustryIds.MOD_ID.length() + 1) + ".png");
        }
        if (model.containsKey("elements")) {
            check(textures.containsKey("particle"));
            List<Object> elements = list(model.get("elements"));
            check(!elements.isEmpty());
            for (Object raw : elements) {
                Map<String, Object> element = object(raw);
                double[] from = numbers(element.get("from"), 3);
                double[] to = numbers(element.get("to"), 3);
                for (int axis = 0; axis < 3; axis++) {
                    check(from[axis] >= -16 && to[axis] <= 32 && from[axis] < to[axis]);
                }
                Map<String, Object> faces = object(element.get("faces"));
                check(!faces.isEmpty());
                for (Map.Entry<String, Object> entry : faces.entrySet()) {
                    check(Set.of("down", "up", "north", "south", "west", "east").contains(entry.getKey()));
                    Map<String, Object> face = object(entry.getValue());
                    String reference = (String) face.get("texture");
                    check(reference.startsWith("#") && textures.containsKey(reference.substring(1)));
                    double[] uv = numbers(face.get("uv"), 4);
                    for (double v : uv) check(v >= 0 && v <= 16);
                    check(uv[0] != uv[2] && uv[1] != uv[3]);
                    if (face.containsKey("cullface")) equal(entry.getKey(), face.get("cullface"));
                }
            }
        }
        return textures;
    }

    private static double[] numbers(Object value, int size) {
        List<Object> list = list(value);
        equal(size, list.size());
        double[] result = new double[size];
        for (int i = 0; i < size; i++) result[i] = ((Number) list.get(i)).doubleValue();
        return result;
    }

    private static void png16(String path) throws IOException {
        try (InputStream raw = open(path); DataInputStream in = new DataInputStream(raw)) {
            equal(0x89504E470D0A1A0AL, in.readLong());
            in.readInt();
            equal(0x49484452, in.readInt()); // IHDR
            equal(16, in.readInt());
            equal(16, in.readInt());
        }
    }

    private static boolean exists(String path) {
        return IndustrySelfTest.class.getClassLoader().getResource(path) != null;
    }

    private static InputStream open(String path) {
        InputStream stream = IndustrySelfTest.class.getClassLoader().getResourceAsStream(path);
        if (stream == null) throw new AssertionError("Missing resource: " + path);
        checks++;
        return stream;
    }

    private static Object json(String path) throws IOException {
        try (InputStream stream = open(path)) {
            try {
                return new Json(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).document();
            } catch (RuntimeException exception) {
                throw new AssertionError("Invalid JSON in " + path + ": " + exception.getMessage(), exception);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value) {
        if (!(value instanceof Map)) throw new AssertionError("Expected JSON object but got " + value);
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object value) {
        if (!(value instanceof List)) throw new AssertionError("Expected JSON array but got " + value);
        return (List<Object>) value;
    }

    /** Minimal strict JSON reader for test resources (objects, arrays, strings, numbers, literals). */
    private static final class Json {
        private final String text;
        private int at;

        Json(String text) { this.text = text; }

        Object document() {
            Object value = value();
            space();
            if (at != text.length()) throw error("trailing content");
            return value;
        }

        private Object value() {
            space();
            if (at >= text.length()) throw error("unexpected end");
            char c = text.charAt(at);
            if (c == '{') {
                at++;
                Map<String, Object> map = new LinkedHashMap<>();
                space();
                if (peek('}')) return map;
                do {
                    space();
                    String key = string();
                    space();
                    expect(':');
                    if (map.put(key, value()) != null) throw error("duplicate key " + key);
                    space();
                } while (peek(','));
                expect('}');
                return map;
            }
            if (c == '[') {
                at++;
                List<Object> values = new ArrayList<>();
                space();
                if (peek(']')) return values;
                do {
                    values.add(value());
                    space();
                } while (peek(','));
                expect(']');
                return values;
            }
            if (c == '"') return string();
            if (text.startsWith("true", at)) { at += 4; return Boolean.TRUE; }
            if (text.startsWith("false", at)) { at += 5; return Boolean.FALSE; }
            int start = at;
            while (at < text.length() && "+-0123456789.eE".indexOf(text.charAt(at)) >= 0) at++;
            if (start == at) throw error("unexpected character '" + c + "'");
            return Double.valueOf(text.substring(start, at));
        }

        private String string() {
            expect('"');
            StringBuilder builder = new StringBuilder();
            while (true) {
                if (at >= text.length()) throw error("unterminated string");
                char c = text.charAt(at++);
                if (c == '"') return builder.toString();
                if (c == '\\') {
                    char escaped = text.charAt(at++);
                    switch (escaped) {
                        case '"', '\\', '/' -> builder.append(escaped);
                        case 'n' -> builder.append('\n');
                        case 't' -> builder.append('\t');
                        case 'u' -> { builder.append((char) Integer.parseInt(text.substring(at, at + 4), 16)); at += 4; }
                        default -> throw error("unsupported escape");
                    }
                } else {
                    builder.append(c);
                }
            }
        }

        private void space() { while (at < text.length() && Character.isWhitespace(text.charAt(at))) at++; }
        private boolean peek(char c) {
            if (at < text.length() && text.charAt(at) == c) { at++; return true; }
            return false;
        }
        private void expect(char c) { if (!peek(c)) throw error("expected '" + c + "'"); }
        private RuntimeException error(String message) { return new IllegalStateException(message + " at offset " + at); }
    }

    // -------------------------------------------------------------- helpers

    private static void check(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("check " + checks + " failed");
    }

    private static void equal(Object expected, Object actual) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("check " + checks + ": expected " + expected + " but got " + actual);
        }
    }

    private static void throwsIae(Runnable action) {
        checks++;
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("check " + checks + ": expected IllegalArgumentException");
    }
}
