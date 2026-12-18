package io.github.codingjona.jonacraft.terra;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Structural guard for the bundled data files. The game is never launched by this test, so it only
 * catches syntax errors, typos in ids and missing keys; it cannot prove that Minecraft accepts the data.
 */
public final class WorldgenDataSelfTest {
    private static final String BIOME_ID = "jonacraft_terra:maple_wood";
    private static final String PRESET_ID = "jonacraft_terra:maple_wood_preview";
    private static final String DATA = "data/jonacraft_terra/worldgen/";
    private static int checks;

    public static void main(String[] args) throws IOException {
        parserRejectsBrokenJson();
        check(BiomeSelector.MAPLE_WOOD.equals(BIOME_ID), "selector constant");
        check(BiomeSelector.verticalSlice().ids().contains(BIOME_ID), "biome id in selector rule table");
        biome();
        preset();
        tagAndLang();
        modMetadata();
        System.out.println("WorldgenDataSelfTest passed: " + checks
                + " checks (JSON structure only, Minecraft not launched)");
    }

    private static void biome() throws IOException {
        Map<String, Object> biome = object(load(DATA + "biome/maple_wood.json"));
        double temperature = number(biome, "temperature");
        double downfall = number(biome, "downfall");
        check(temperature >= 0.5 && temperature <= 0.8, "temperate temperature");
        check(downfall >= 0.4 && downfall <= 0.9, "temperate downfall");
        check(Boolean.TRUE.equals(biome.get("has_precipitation")), "has_precipitation");

        Map<String, Object> effects = object(biome.get("effects"));
        for (String key : List.of("sky_color", "fog_color", "water_color", "water_fog_color",
                "foliage_color", "grass_color")) {
            double colour = number(effects, key);
            check(colour == Math.rint(colour) && colour >= 0 && colour <= 0xFFFFFF, "colour " + key);
        }
        // Autumn look: foliage is clearly more red than green or blue.
        int foliage = (int) number(effects, "foliage_color");
        int red = foliage >> 16 & 255, green = foliage >> 8 & 255, blue = foliage & 255;
        check(red > green + 40 && green > blue, "warm foliage colour");

        Map<String, Object> spawners = object(biome.get("spawners"));
        for (String category : List.of("monster", "creature", "ambient", "axolotls",
                "underground_water_creature", "water_creature", "water_ambient", "misc")) {
            for (Object entry : list(spawners.get(category))) {
                Map<String, Object> spawner = object(entry);
                vanillaId(spawner.get("type"));
                check(number(spawner, "weight") >= 1, "spawner weight");
                check(number(spawner, "minCount") >= 1
                        && number(spawner, "minCount") <= number(spawner, "maxCount"), "spawner counts");
            }
        }
        check(spawners.size() == 8, "no unknown spawn category");
        check(!list(spawners.get("creature")).isEmpty() && !list(spawners.get("monster")).isEmpty(),
                "animals and monsters spawn");
        object(biome.get("spawn_costs"));

        Map<String, Object> carvers = object(biome.get("carvers"));
        check(carvers.size() == 1, "only the air carver step exists in 1.21.1");
        for (Object carver : list(carvers.get("air"))) vanillaId(carver);

        List<Object> steps = list(biome.get("features"));
        check(steps.size() == 11, "11 feature steps");
        List<String> vegetation = new ArrayList<>();
        int features = 0;
        for (int step = 0; step < steps.size(); step++) {
            for (Object feature : list(steps.get(step))) {
                vanillaId(feature);
                if (step == 9) vegetation.add((String) feature);
                features++;
            }
        }
        check(features >= 40, "default ores, springs and vegetation present");
        check(vegetation.contains("minecraft:trees_birch_and_oak"), "trees in vegetal decoration step");
        // Relative order must match vanilla forest; a different order can crash world creation.
        check(vegetation.indexOf("minecraft:forest_flowers") < vegetation.indexOf("minecraft:trees_birch_and_oak")
                && vegetation.indexOf("minecraft:trees_birch_and_oak") < vegetation.indexOf("minecraft:flower_default")
                && vegetation.indexOf("minecraft:flower_default") < vegetation.indexOf("minecraft:patch_grass_forest"),
                "vanilla forest vegetation order");
        check(list(steps.get(10)).equals(List.of("minecraft:freeze_top_layer")), "top layer step");
        check(biome.size() == 8, "no unknown top-level biome key");
    }

    private static void preset() throws IOException {
        Map<String, Object> dimensions = object(object(load(DATA + "world_preset/maple_wood_preview.json"))
                .get("dimensions"));
        check(dimensions.size() == 3, "three dimensions");
        Map<String, Object> overworld = generator(dimensions, "minecraft:overworld", "minecraft:overworld");
        Map<String, Object> source = object(overworld.get("biome_source"));
        check("minecraft:fixed".equals(source.get("type")), "fixed biome source");
        check(BIOME_ID.equals(source.get("biome")), "preset references the biome id");
        check(source.size() == 2, "no stray biome source key");

        Map<String, Object> nether = object(generator(dimensions, "minecraft:the_nether", "minecraft:nether")
                .get("biome_source"));
        check("minecraft:multi_noise".equals(nether.get("type"))
                && "minecraft:nether".equals(nether.get("preset")), "vanilla nether biome source");
        Map<String, Object> end = object(generator(dimensions, "minecraft:the_end", "minecraft:end")
                .get("biome_source"));
        check("minecraft:the_end".equals(end.get("type")) && end.size() == 1, "vanilla end biome source");
    }

    private static Map<String, Object> generator(Map<String, Object> dimensions, String id, String settings) {
        Map<String, Object> dimension = object(dimensions.get(id));
        check(id.equals(dimension.get("type")), "dimension type " + id);
        Map<String, Object> generator = object(dimension.get("generator"));
        check("minecraft:noise".equals(generator.get("type")), "noise generator " + id);
        check(settings.equals(generator.get("settings")), "noise settings " + id);
        return generator;
    }

    private static void tagAndLang() throws IOException {
        Map<String, Object> tag = object(load("data/minecraft/tags/worldgen/world_preset/normal.json"));
        check(Boolean.FALSE.equals(tag.get("replace")), "tag must not replace vanilla presets");
        check(list(tag.get("values")).equals(List.of(PRESET_ID)), "preset listed on Create World screen");
        for (String language : List.of("en_us", "de_de")) {
            Map<String, Object> lang = object(load("assets/jonacraft_terra/lang/" + language + ".json"));
            for (String key : List.of("biome.jonacraft_terra.maple_wood",
                    "generator.jonacraft_terra.maple_wood_preview")) {
                check(lang.get(key) instanceof String text && !text.isBlank(), language + " " + key);
            }
        }
    }

    private static void modMetadata() throws IOException {
        Map<String, Object> mod = object(load("fabric.mod.json"));
        check(BiomeSelector.NAMESPACE.equals(mod.get("id")), "mod id equals data namespace");
        check("MIT".equals(mod.get("license")), "license");
        check(mod.get("version") instanceof String version && version.matches("[0-9][0-9A-Za-z.+-]*"),
                "version was expanded");
        Map<String, Object> depends = object(mod.get("depends"));
        check("1.21.1".equals(depends.get("minecraft")) && ">=21".equals(depends.get("java")), "game and java");
        check(depends.containsKey("jonacraft_core") && depends.containsKey("fabric-api"), "module dependencies");
        String entry = (String) list(object(mod.get("entrypoints")).get("main")).get(0);
        check(WorldgenDataSelfTest.class.getClassLoader()
                .getResource(entry.replace('.', '/') + ".class") != null, "entrypoint class exists");
    }

    private static void parserRejectsBrokenJson() {
        check(object(Json.parse("{\"a\":[1,-2.5e1,true,null,\"x\\n\\u0041\"]}")).get("a")
                .equals(java.util.Arrays.asList(1.0, -25.0, true, null, "x\nA")), "parser values");
        for (String broken : List.of("", "{", "{\"a\":1,}", "[1,]", "{\"a\":1}x", "{a:1}", "{\"a\":1,\"a\":2}",
                "[01]", "\"\\q\"", "[1 2]", "nul", "{\"a\" 1}", "// c\n{}")) {
            try {
                Json.parse(broken);
            } catch (IllegalArgumentException expected) {
                checks++;
                continue;
            }
            throw new AssertionError("Parser accepted broken JSON: " + broken);
        }
    }

    private static Object load(String path) throws IOException {
        try (InputStream in = WorldgenDataSelfTest.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) throw new AssertionError("Missing resource: " + path);
            try {
                Object value = Json.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                checks++;
                return value;
            } catch (IllegalArgumentException e) {
                throw new AssertionError("Invalid JSON in " + path + ": " + e.getMessage());
            }
        }
    }

    private static void vanillaId(Object value) {
        check(value instanceof String id && id.matches("minecraft:[a-z0-9_]+"), "vanilla id: " + value);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value) {
        check(value instanceof Map, "expected object, got " + value);
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object value) {
        check(value instanceof List, "expected array, got " + value);
        return (List<Object>) value;
    }

    private static double number(Map<String, Object> map, String key) {
        check(map.get(key) instanceof Double, "expected number at " + key);
        return (Double) map.get(key);
    }

    private static void check(boolean value, String what) {
        if (!value) throw new AssertionError("Worldgen data check failed: " + what);
        checks++;
    }

    /** Minimal strict RFC 8259 parser: no comments, trailing commas or duplicate keys. Test use only. */
    private static final class Json {
        private final String text;
        private int at;

        private Json(String text) {
            this.text = text;
        }

        static Object parse(String text) {
            Json json = new Json(text);
            Object value = json.value(0);
            json.space();
            if (json.at != text.length()) throw json.error("trailing content");
            return value;
        }

        private Object value(int depth) {
            if (depth > 64) throw error("nesting too deep");
            space();
            if (at >= text.length()) throw error("unexpected end");
            char c = text.charAt(at);
            if (c == '{') return object(depth);
            if (c == '[') return array(depth);
            if (c == '"') return string();
            if (literal("true")) return Boolean.TRUE;
            if (literal("false")) return Boolean.FALSE;
            if (literal("null")) return null;
            return number();
        }

        private Map<String, Object> object(int depth) {
            Map<String, Object> map = new LinkedHashMap<>();
            at++;
            space();
            if (peek('}')) return map;
            while (true) {
                space();
                if (at >= text.length() || text.charAt(at) != '"') throw error("expected key");
                String key = string();
                space();
                expect(':');
                Object value = value(depth + 1);
                if (map.containsKey(key)) throw error("duplicate key " + key);
                map.put(key, value);
                space();
                if (peek('}')) return map;
                expect(',');
            }
        }

        private List<Object> array(int depth) {
            List<Object> values = new ArrayList<>();
            at++;
            space();
            if (peek(']')) return values;
            while (true) {
                values.add(value(depth + 1));
                space();
                if (peek(']')) return values;
                expect(',');
            }
        }

        private String string() {
            StringBuilder out = new StringBuilder();
            at++;
            while (true) {
                if (at >= text.length()) throw error("unterminated string");
                char c = text.charAt(at++);
                if (c == '"') return out.toString();
                if (c < 0x20) throw error("control character in string");
                if (c != '\\') {
                    out.append(c);
                    continue;
                }
                if (at >= text.length()) throw error("unterminated escape");
                char escape = text.charAt(at++);
                switch (escape) {
                    case '"', '\\', '/' -> out.append(escape);
                    case 'b' -> out.append('\b');
                    case 'f' -> out.append('\f');
                    case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r');
                    case 't' -> out.append('\t');
                    case 'u' -> {
                        if (at + 4 > text.length() || !text.substring(at, at + 4).matches("[0-9a-fA-F]{4}"))
                            throw error("bad unicode escape");
                        out.append((char) Integer.parseInt(text.substring(at, at + 4), 16));
                        at += 4;
                    }
                    default -> throw error("bad escape");
                }
            }
        }

        private Double number() {
            int start = at;
            while (at < text.length() && "+-.eE0123456789".indexOf(text.charAt(at)) >= 0) at++;
            String token = text.substring(start, at);
            if (!token.matches("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")) throw error("bad value");
            return Double.valueOf(token);
        }

        private boolean literal(String word) {
            if (!text.startsWith(word, at)) return false;
            at += word.length();
            return true;
        }

        private boolean peek(char c) {
            if (at < text.length() && text.charAt(at) == c) {
                at++;
                return true;
            }
            return false;
        }

        private void expect(char c) {
            if (!peek(c)) throw error("expected '" + c + "'");
        }

        private void space() {
            while (at < text.length() && " \t\r\n".indexOf(text.charAt(at)) >= 0) at++;
        }

        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + " at offset " + at);
        }
    }
}
