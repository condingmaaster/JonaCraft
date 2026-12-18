package io.github.codingjona.jonacraft.building;

import io.github.codingjona.jonacraft.building.logic.BuildingConfig;
import io.github.codingjona.jonacraft.building.logic.SupportMath;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

/** Dependency-free self-test: support-shape analysis, config parsing and shipped resources. Does not start Minecraft. */
public final class BuildingSelfTest {
    private static final Path RES = Path.of("src/main/resources");
    private static final Path MIXIN_SRC = Path.of("src/main/java/io/github/codingjona/jonacraft/building/mixin");
    private static int checks;

    // Supporting outline shapes in pixels, as vanilla 1.21.1 / JonaCraft furniture define them.
    static final double[][] FULL = {{0, 0, 0, 16, 16, 16}};
    static final double[][] BOTTOM_SLAB = {{0, 0, 0, 16, 8, 16}};
    static final double[][] TOP_SLAB = {{0, 8, 0, 16, 16, 16}};
    static final double[][] STAIRS_BOTTOM_NORTH = {{0, 0, 0, 16, 8, 16}, {0, 8, 0, 16, 16, 8}};
    static final double[][] STAIRS_TOP_NORTH = {{0, 8, 0, 16, 16, 16}, {0, 0, 0, 16, 8, 8}};
    static final double[][] FENCE_POST = {{6, 0, 6, 10, 16, 10}};
    static final double[][] WALL_POST = {{4, 0, 4, 12, 16, 12}};
    static final double[][] TRAPDOOR_CLOSED_BOTTOM = {{0, 0, 0, 16, 3, 16}};
    static final double[][] TRAPDOOR_OPEN_NORTH = {{0, 0, 13, 16, 16, 16}};
    static final double[][] CARPET = {{0, 0, 0, 16, 1, 16}};
    static final double[][] BREWING_STAND = {{1, 0, 1, 15, 2, 15}, {7, 0, 7, 9, 14, 9}};
    /** jonacraft_furniture side table (Boxes.SIDE_TABLE). */
    static final double[][] SIDE_TABLE = {{1, 12, 1, 15, 14, 15}, {3, 4, 3, 13, 5, 13},
            {2, 0, 2, 4, 12, 4}, {12, 0, 2, 14, 12, 4}, {2, 0, 12, 4, 12, 14}, {12, 0, 12, 14, 12, 14}};
    /** jonacraft_furniture wall shelf facing north (Boxes.WALL_SHELF). */
    static final double[][] WALL_SHELF = {{0, 8, 9, 16, 10, 16}, {3, 3, 15, 4, 8, 16}, {12, 3, 15, 13, 8, 16},
            {3, 7, 10, 4, 8, 15}, {12, 7, 10, 13, 8, 15}};

    // Object footprints {minX, minZ, maxX, maxZ} in pixels.
    static final double[] LANTERN = {5, 5, 11, 11};
    static final double[] TORCH = {6, 6, 10, 10};
    static final double[] CANDLE = {7, 7, 9, 9};
    static final double[] FLOWER_POT = {5, 5, 11, 11};

    public static void main(String[] args) throws IOException {
        shapes();
        config();
        resources();
        System.out.println("BuildingSelfTest passed: " + checks + " checks");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static SupportMath.Result run(double[][] pixels, double[] footprintPx) {
        double[] f = new double[4];
        for (int i = 0; i < 4; i++) {
            f[i] = footprintPx[i] / 16.0;
        }
        return SupportMath.analyse(SupportMath.px(pixels), f);
    }

    private static void expect(String name, double[][] shape, double[] footprint, boolean supported, double height,
            double offset) {
        SupportMath.Result r = run(shape, footprint);
        check(r.supported(0.5) == supported, name + ": supported expected " + supported + " but " + r);
        if (supported) {
            check(Math.abs(r.height() - height) < 1e-9, name + ": height " + r);
            check(Math.abs(r.seatOffset() - offset) < 1e-9, name + ": offset " + r.seatOffset());
        }
    }

    private static void shapes() {
        for (double[] obj : List.of(LANTERN, TORCH, CANDLE, FLOWER_POT)) {
            String o = java.util.Arrays.toString(obj);
            expect("full block " + o, FULL, obj, true, 1, 0);
            expect("bottom slab " + o, BOTTOM_SLAB, obj, true, 0.5, -0.5);
            expect("top slab " + o, TOP_SLAB, obj, true, 1, 0);
            expect("stairs bottom " + o, STAIRS_BOTTOM_NORTH, obj, true, 1, 0);
            expect("stairs top " + o, STAIRS_TOP_NORTH, obj, true, 1, 0);
            expect("trapdoor closed " + o, TRAPDOOR_CLOSED_BOTTOM, obj, true, 3 / 16.0, 3 / 16.0 - 1);
            expect("trapdoor open " + o, TRAPDOOR_OPEN_NORTH, obj, false, 0, 0);
            expect("carpet " + o, CARPET, obj, true, 1 / 16.0, 1 / 16.0 - 1);
            expect("side table " + o, SIDE_TABLE, obj, true, 14 / 16.0, 14 / 16.0 - 1);
            expect("wall shelf " + o, WALL_SHELF, obj, false, 0, 0);
            expect("wall post " + o, WALL_POST, obj, true, 1, 0);
        }
        // Stairs: exactly half of a centred footprint touches the upper step.
        check(Math.abs(run(STAIRS_BOTTOM_NORTH, LANTERN).coverage() - 0.5) < 1e-9, "stairs coverage");
        check(!run(STAIRS_BOTTOM_NORTH, LANTERN).supported(0.6), "stairs need min coverage <= 0.5");
        // Fence post: full for torch and candle, too small for a lantern by this rule (vanilla CENTER allows it).
        expect("fence torch", FENCE_POST, TORCH, true, 1, 0);
        expect("fence candle", FENCE_POST, CANDLE, true, 1, 0);
        expect("fence lantern", FENCE_POST, LANTERN, false, 0, 0);
        check(Math.abs(run(FENCE_POST, LANTERN).coverage() - 16 / 36.0) < 1e-9, "fence lantern coverage");
        // Brewing stand: the rod is the highest point and too small; never seat onto the base plate.
        expect("brewing stand lantern", BREWING_STAND, LANTERN, false, 0, 0);
        expect("brewing stand candle", BREWING_STAND, CANDLE, true, 14 / 16.0, 14 / 16.0 - 1);
        // Nothing below / empty footprint.
        check(!SupportMath.analyse(new double[0][], new double[] {0, 0, 1, 1}).supported(0.1), "no boxes");
        check(SupportMath.analyse(SupportMath.px(FULL), new double[] {0.5, 0.5, 0.5, 0.5}).coverage() == 0,
                "empty footprint");
        // Shapes taller than a block (fence collision) are never handled by the rule.
        check(!SupportMath.analyse(SupportMath.px(new double[][] {{0, 0, 0, 16, 24, 16}}),
                new double[] {0.25, 0.25, 0.75, 0.75}).supported(0.5), "taller than a block");
        check(run(FULL, LANTERN).seatOffset() == 0, "no offset at the boundary");
    }

    private static void config() throws IOException {
        BuildingConfig d = BuildingConfig.parse(new Properties());
        check(d.equals(BuildingConfig.DEFAULTS), "empty file gives defaults");
        check(d.enabled() && d.seating() && d.minTopCoverage() == 0.5, "safe defaults");
        Properties p = new Properties();
        p.load(new StringReader(d.toFileText()));
        check(BuildingConfig.parse(p).equals(d), "defaults round-trip through the written file");
        p = new Properties();
        p.setProperty("low_support.enabled", "nope");
        p.setProperty("low_support.min_top_coverage", "7");
        p.setProperty("low_support.torch", "FALSE");
        BuildingConfig c = BuildingConfig.parse(p);
        check(c.enabled(), "garbage boolean falls back");
        check(c.minTopCoverage() == 1.0, "coverage clamped high");
        check(!c.allows("torch") && c.allows("lantern") && c.allows("whatever"), "per-kind switch");
        check(c.allows("head") && d.head(), "heads on by default");
        p.setProperty("low_support.head", "false");
        check(!BuildingConfig.parse(p).allows("head"), "head switch");
        p.remove("low_support.head");
        p.setProperty("low_support.min_top_coverage", "abc");
        check(BuildingConfig.parse(p).minTopCoverage() == 0.5, "bad number falls back");
        p.setProperty("low_support.min_top_coverage", "-3");
        check(BuildingConfig.parse(p).minTopCoverage() == 0.1, "coverage clamped low");
        p.setProperty("low_support.enabled", "false");
        BuildingConfig off = BuildingConfig.parse(p);
        for (String kind : BuildingConfig.KINDS) {
            check(!off.allows(kind), "master switch disables " + kind);
        }
    }

    // ------------------------------------------------------------------ resources
    private static void resources() throws IOException {
        check(Files.isDirectory(RES), "run from the module directory");
        Map<String, Object> mod = object(parse(RES.resolve("fabric.mod.json")));
        check("jonacraft_building".equals(mod.get("id")), "mod id");
        check("*".equals(mod.get("environment")), "mod runs on both sides");
        check("MIT".equals(mod.get("license")), "license");
        Map<String, Object> depends = object(mod.get("depends"));
        check("1.21.1".equals(depends.get("minecraft")) && ">=21".equals(depends.get("java"))
                && depends.containsKey("fabric-api"), "depends");
        for (Object key : depends.keySet()) {
            check(!((String) key).startsWith("jonacraft"), "no dependency on other JonaCraft modules");
        }
        List<Object> mixinRefs = list(mod.get("mixins"));
        check(mixinRefs.equals(List.of("jonacraft_building.mixins.json")), "common mixin config (no client env)");

        Map<String, Object> mixins = object(parse(RES.resolve("jonacraft_building.mixins.json")));
        check("JAVA_21".equals(mixins.get("compatibilityLevel")), "compatibility level");
        check("jonacraft_building.refmap.json".equals(mixins.get("refmap")), "refmap name");
        check(list(mixins.get("server")).isEmpty(), "no server-only mixins");
        List<Object> common = list(mixins.get("mixins"));
        List<Object> client = list(mixins.get("client"));
        check(!common.isEmpty(), "mixins listed");
        List<String> sources = new ArrayList<>();
        try (Stream<Path> files = Files.list(MIXIN_SRC)) {
            files.filter(Files::isRegularFile)
                    .forEach(f -> sources.add(f.getFileName().toString().replace(".java", "")));
        }
        for (Object name : common) {
            check(sources.contains((String) name), "common mixin class exists: " + name);
            check(!((String) name).contains("client"), "no client mixin in the common list: " + name);
        }
        check(sources.size() == common.size(), "every common mixin source is listed");
        List<String> clientSources = new ArrayList<>();
        try (Stream<Path> files = Files.list(MIXIN_SRC.resolve("client"))) {
            files.forEach(f -> clientSources.add("client." + f.getFileName().toString().replace(".java", "")));
        }
        for (Object name : client) {
            check(clientSources.contains((String) name), "client mixin class exists: " + name);
        }
        check(clientSources.size() == client.size(), "every client mixin source is listed");
        check(client.contains("client.SkullBlockRendererMixin"), "head renderer mixin is client-only");

        Path tags = RES.resolve("data/jonacraft_building/tags/block");
        for (String tag : List.of("low_support_objects", "never_support")) {
            Map<String, Object> json = object(parse(tags.resolve(tag + ".json")));
            check(Boolean.FALSE.equals(json.get("replace")), tag + " must not replace");
            List<Object> values = list(json.get("values"));
            check(!values.isEmpty(), tag + " has values");
            for (Object v : values) {
                String s = v instanceof String str ? str : (String) object(v).get("id");
                check(s.matches("#?[a-z0-9_.-]+:[a-z0-9_./-]+"), tag + ": bad id " + s);
            }
        }
        List<Object> objects = list(object(parse(tags.resolve("low_support_objects.json"))).get("values"));
        check(objects.contains("minecraft:lantern") && objects.contains("minecraft:torch")
                && objects.contains("#minecraft:candles") && objects.contains("#minecraft:flower_pots"),
                "default objects");
        check(!objects.contains("minecraft:wall_torch"), "wall torches stay vanilla");
        check(objects.contains("minecraft:player_head") && objects.contains("minecraft:skeleton_skull"),
                "floor heads take part");
        for (Object o : objects) {
            check(!((String) o).contains("wall_"), "wall variants stay vanilla: " + o);
        }
        List<Object> never = list(object(parse(tags.resolve("never_support.json"))).get("values"));
        check(never.contains("minecraft:cake") && never.contains("#minecraft:candle_cakes"), "cake stays vanilla");
    }

    // ------------------------------------------------------------------ tiny JSON reader
    private static Object parse(Path file) throws IOException {
        Json j = new Json(Files.readString(file, StandardCharsets.UTF_8));
        Object v = j.value();
        j.ws();
        check(j.i == j.s.length(), "trailing content in " + file);
        return v;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object o) {
        check(o instanceof Map, "expected object");
        return (Map<String, Object>) o;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object o) {
        check(o instanceof List, "expected array");
        return (List<Object>) o;
    }

    private static final class Json {
        final String s;
        int i;

        Json(String s) {
            this.s = s;
        }

        void ws() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
                i++;
            }
        }

        Object value() {
            ws();
            char c = s.charAt(i);
            if (c == '{') {
                Map<String, Object> m = new LinkedHashMap<>();
                i++;
                ws();
                if (s.charAt(i) == '}') {
                    i++;
                    return m;
                }
                while (true) {
                    ws();
                    String k = string();
                    ws();
                    expectChar(':');
                    check(m.put(k, value()) == null, "duplicate key " + k);
                    ws();
                    if (s.charAt(i) == ',') {
                        i++;
                    } else {
                        expectChar('}');
                        return m;
                    }
                }
            }
            if (c == '[') {
                List<Object> l = new ArrayList<>();
                i++;
                ws();
                if (s.charAt(i) == ']') {
                    i++;
                    return l;
                }
                while (true) {
                    l.add(value());
                    ws();
                    if (s.charAt(i) == ',') {
                        i++;
                    } else {
                        expectChar(']');
                        return l;
                    }
                }
            }
            if (c == '"') {
                return string();
            }
            for (String lit : List.of("true", "false", "null")) {
                if (s.startsWith(lit, i)) {
                    i += lit.length();
                    return lit.equals("null") ? null : Boolean.valueOf(lit);
                }
            }
            int start = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) {
                i++;
            }
            check(i > start, "bad JSON at " + start);
            return Double.parseDouble(s.substring(start, i));
        }

        String string() {
            expectChar('"');
            StringBuilder b = new StringBuilder();
            while (s.charAt(i) != '"') {
                char c = s.charAt(i++);
                if (c == '\\') {
                    char e = s.charAt(i++);
                    b.append(switch (e) {
                        case 'n' -> '\n';
                        case 't' -> '\t';
                        case 'u' -> {
                            char u = (char) Integer.parseInt(s.substring(i, i + 4), 16);
                            i += 4;
                            yield u;
                        }
                        default -> e;
                    });
                } else {
                    b.append(c);
                }
            }
            i++;
            return b.toString();
        }

        void expectChar(char c) {
            check(i < s.length() && s.charAt(i) == c, "expected '" + c + "' at " + i);
            i++;
        }
    }
}
